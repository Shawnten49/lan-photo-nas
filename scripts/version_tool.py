#!/usr/bin/env python3
from __future__ import annotations

import argparse
import json
import re
import sys
from dataclasses import dataclass
from pathlib import Path


PROJECT_ROOT = Path(__file__).resolve().parent.parent
VERSION_FILE = PROJECT_ROOT / "version.json"
SEMVER_PATTERN = re.compile(r"^(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)$")


class VersionError(RuntimeError):
    pass


@dataclass(frozen=True)
class VersionConfig:
    version: str
    build: int

    @property
    def windows_file_version(self) -> str:
        return f"{self.version}.0"

    @property
    def windows_version_tuple(self) -> tuple[int, int, int, int]:
        major, minor, patch = (int(part) for part in self.version.split("."))
        return major, minor, patch, 0


def load_version_config(path: Path = VERSION_FILE) -> VersionConfig:
    try:
        payload = json.loads(path.read_text(encoding="utf-8"))
    except FileNotFoundError as exc:
        raise VersionError(f"Version file not found: {path}") from exc
    except json.JSONDecodeError as exc:
        raise VersionError(f"Invalid JSON in {path}: {exc}") from exc

    if not isinstance(payload, dict):
        raise VersionError("version.json root value must be an object")

    version = payload.get("version")
    build = payload.get("build")
    if not isinstance(version, str) or not SEMVER_PATTERN.fullmatch(version):
        raise VersionError(
            "version.json field 'version' must use MAJOR.MINOR.PATCH, "
            "for example 0.7.3"
        )
    if isinstance(build, bool) or not isinstance(build, int) or build <= 0:
        raise VersionError("version.json field 'build' must be a positive integer")

    numeric_parts = [int(part) for part in version.split(".")]
    if any(part > 65535 for part in numeric_parts):
        raise VersionError("Windows version components must be between 0 and 65535")
    if build > 2_147_483_647:
        raise VersionError("Android build/versionCode must fit in a signed 32-bit integer")

    return VersionConfig(version=version, build=build)


def render_windows_version_info(config: VersionConfig) -> str:
    file_version = config.windows_file_version
    filevers = config.windows_version_tuple
    filevers_text = ", ".join(str(part) for part in filevers)
    return f"""VSVersionInfo(
  ffi=FixedFileInfo(
    filevers=({filevers_text}),
    prodvers=({filevers_text}),
    mask=0x3f,
    flags=0x0,
    OS=0x40004,
    fileType=0x1,
    subtype=0x0,
    date=(0, 0)
  ),
  kids=[
    StringFileInfo(
      [
        StringTable(
          u'040904B0',
          [
            StringStruct(u'CompanyName', u'LanPhotoNAS'),
            StringStruct(u'FileDescription', u'LanPhotoNAS personal photo NAS'),
            StringStruct(u'FileVersion', u'{file_version}'),
            StringStruct(u'InternalName', u'LanPhotoNAS'),
            StringStruct(u'OriginalFilename', u'LanPhotoNAS.exe'),
            StringStruct(u'ProductName', u'LanPhotoNAS'),
            StringStruct(u'ProductVersion', u'{file_version}')
          ]
        )
      ]
    ),
    VarFileInfo([VarStruct(u'Translation', [1033, 1200])])
  ]
)
"""


def write_windows_version_file(config: VersionConfig, output: Path) -> None:
    output.parent.mkdir(parents=True, exist_ok=True)
    temporary = output.with_suffix(output.suffix + ".tmp")
    temporary.write_text(render_windows_version_info(config), encoding="utf-8")
    temporary.replace(output)


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        description="Read and validate the LanPhotoNAS release version."
    )
    subparsers = parser.add_subparsers(dest="command", required=True)
    subparsers.add_parser("validate", help="Validate version.json")
    subparsers.add_parser("show", help="Print version.json")
    subparsers.add_parser("version", help="Print the semantic version")
    subparsers.add_parser("build", help="Print the build number")

    windows_file = subparsers.add_parser(
        "windows-version-file",
        help="Generate the PyInstaller Windows PE version resource",
    )
    windows_file.add_argument(
        "--output",
        type=Path,
        default=PROJECT_ROOT / "build" / "windows-version-info.txt",
    )
    return parser


def main(argv: list[str] | None = None) -> int:
    args = build_parser().parse_args(argv)
    try:
        config = load_version_config()
        if args.command == "validate":
            print(
                f"version={config.version} build={config.build} "
                f"windows={config.windows_file_version}"
            )
        elif args.command == "show":
            print(
                json.dumps(
                    {"version": config.version, "build": config.build},
                    ensure_ascii=False,
                    indent=2,
                )
            )
        elif args.command == "version":
            print(config.version)
        elif args.command == "build":
            print(config.build)
        elif args.command == "windows-version-file":
            output = args.output.resolve()
            write_windows_version_file(config, output)
            print(output)
        return 0
    except VersionError as exc:
        print(f"Version configuration error: {exc}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
