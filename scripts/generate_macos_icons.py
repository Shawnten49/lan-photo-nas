#!/usr/bin/env python3
from __future__ import annotations

import argparse
import math
import shutil
import subprocess
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageOps


APP_ICON_SIZE = 1024
APP_ICON_CONTENT_RATIO = 0.82
SQUIRCLE_EXPONENT = 5.0
SQUIRCLE_EDGE_SAMPLES = 4096
ICONSET_SIZES = (
    ("icon_16x16.png", 16),
    ("icon_16x16@2x.png", 32),
    ("icon_32x32.png", 32),
    ("icon_32x32@2x.png", 64),
    ("icon_128x128.png", 128),
    ("icon_128x128@2x.png", 256),
    ("icon_256x256.png", 256),
    ("icon_256x256@2x.png", 512),
    ("icon_512x512.png", 512),
    ("icon_512x512@2x.png", 1024),
)


def _load_square_source(path: Path) -> Image.Image:
    if not path.is_file():
        raise FileNotFoundError(f"source image not found: {path}")
    with Image.open(path) as source:
        image = ImageOps.exif_transpose(source).convert("RGBA")
    side = min(image.width, image.height)
    left = (image.width - side) // 2
    top = (image.height - side) // 2
    return image.crop((left, top, left + side, top + side))


def _squircle_mask(
    size: int,
    *,
    exponent: float = SQUIRCLE_EXPONENT,
    supersample: int = 4,
) -> Image.Image:
    """Build a smooth continuous-corner superellipse mask."""
    canvas_size = size * supersample
    center = canvas_size / 2
    radius = canvas_size / 2
    points: list[tuple[float, float]] = []
    for index in range(SQUIRCLE_EDGE_SAMPLES):
        angle = math.tau * index / SQUIRCLE_EDGE_SAMPLES
        cosine = math.cos(angle)
        sine = math.sin(angle)
        x = math.copysign(
            abs(cosine) ** (2.0 / exponent),
            cosine,
        )
        y = math.copysign(
            abs(sine) ** (2.0 / exponent),
            sine,
        )
        points.append((center + x * radius, center + y * radius))

    mask = Image.new("L", (canvas_size, canvas_size), 0)
    ImageDraw.Draw(mask).polygon(points, fill=255)
    return mask.resize((size, size), Image.Resampling.LANCZOS)


def _build_app_icon_master(source_path: Path) -> Image.Image:
    source = _load_square_source(source_path)
    tile_size = round(APP_ICON_SIZE * APP_ICON_CONTENT_RATIO)
    offset = (APP_ICON_SIZE - tile_size) // 2
    tile = source.resize(
        (tile_size, tile_size),
        Image.Resampling.LANCZOS,
    )
    mask = _squircle_mask(tile_size)

    canvas = Image.new(
        "RGBA",
        (APP_ICON_SIZE, APP_ICON_SIZE),
        (0, 0, 0, 0),
    )

    # A restrained ambient shadow makes the inset icon sit naturally on the
    # Dock without introducing a visible dark border.
    shadow_mask = Image.new("L", canvas.size, 0)
    shadow_mask.paste(mask, (offset, offset + 10))
    shadow_mask = shadow_mask.filter(ImageFilter.GaussianBlur(22))
    shadow = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    shadow.putalpha(shadow_mask.point(lambda value: round(value * 0.17)))
    canvas.alpha_composite(shadow)

    canvas.paste(tile, (offset, offset), mask)
    return canvas


def _generate_iconset(master: Image.Image, iconset_dir: Path) -> None:
    if iconset_dir.exists():
        shutil.rmtree(iconset_dir)
    iconset_dir.mkdir(parents=True)
    for name, size in ICONSET_SIZES:
        master.resize(
            (size, size),
            Image.Resampling.LANCZOS,
        ).save(iconset_dir / name, format="PNG")


def _draw_tray_icon(size: int) -> Image.Image:
    scale = 8
    canvas_size = size * scale
    image = Image.new("RGBA", (canvas_size, canvas_size), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)

    def sx(value: float) -> int:
        return round(value * canvas_size / size)

    line_width = max(scale, round(canvas_size * 0.065))
    frame = (
        sx(3.2),
        sx(7.0),
        sx(size - 3.2),
        sx(size - 4.2),
    )
    draw.rounded_rectangle(
        frame,
        radius=sx(size * 0.16),
        outline=(0, 0, 0, 255),
        width=line_width,
    )

    sun_radius = sx(size * 0.075)
    sun_center = (sx(size * 0.67), sx(size * 0.34))
    draw.ellipse(
        (
            sun_center[0] - sun_radius,
            sun_center[1] - sun_radius,
            sun_center[0] + sun_radius,
            sun_center[1] + sun_radius,
        ),
        outline=(0, 0, 0, 255),
        width=line_width,
    )

    mountain = [
        (sx(size * 0.16), sx(size * 0.76)),
        (sx(size * 0.36), sx(size * 0.49)),
        (sx(size * 0.51), sx(size * 0.64)),
        (sx(size * 0.70), sx(size * 0.40)),
        (sx(size * 0.88), sx(size * 0.76)),
    ]
    draw.line(
        mountain,
        fill=(0, 0, 0, 255),
        width=line_width,
        joint="curve",
    )
    draw.line(
        [
            (sx(size * 0.16), sx(size * 0.76)),
            (sx(size * 0.88), sx(size * 0.76)),
        ],
        fill=(0, 0, 0, 255),
        width=line_width,
    )
    return image.resize((size, size), Image.Resampling.LANCZOS)


def _generate_tray_icons(assets_dir: Path) -> None:
    _draw_tray_icon(22).save(
        assets_dir / "tray_iconTemplate.png",
        format="PNG",
    )
    _draw_tray_icon(44).save(
        assets_dir / "tray_iconTemplate@2x.png",
        format="PNG",
    )


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Generate macOS app and menu-bar icons for LanPhotoNAS."
    )
    parser.add_argument(
        "--source",
        type=Path,
        default=Path("assets/logo_raw.png"),
        help="High-resolution square source image.",
    )
    parser.add_argument(
        "--assets-dir",
        type=Path,
        default=Path("assets"),
        help="Output assets directory.",
    )
    args = parser.parse_args()

    assets_dir = args.assets_dir.resolve()
    assets_dir.mkdir(parents=True, exist_ok=True)
    source_path = args.source.resolve()
    if not source_path.is_file():
        ico_fallback = assets_dir / "LanPhotoNAS.ico"
        if not ico_fallback.is_file():
            raise SystemExit(
                "Provide assets/logo_raw.png or assets/LanPhotoNAS.ico"
            )
        with Image.open(ico_fallback) as source:
            extracted = ImageOps.exif_transpose(source).convert("RGBA")
            extracted.save(source_path, format="PNG")
        print(f"Created source image from ICO fallback: {source_path}")

    master = _build_app_icon_master(source_path)
    master_path = assets_dir / "app_icon_1024.png"
    master.save(master_path, format="PNG")

    iconset_dir = assets_dir / "AppIcon.iconset"
    _generate_iconset(master, iconset_dir)
    _generate_tray_icons(assets_dir)

    icns_path = assets_dir / "app_icon.icns"
    if shutil.which("iconutil") is None:
        raise SystemExit(
            "iconutil is required to create app_icon.icns on macOS"
        )
    subprocess.run(
        [
            "iconutil",
            "-c",
            "icns",
            str(iconset_dir),
            "-o",
            str(icns_path),
        ],
        check=True,
    )
    print(f"Created {icns_path}")
    print(f"Created {assets_dir / 'tray_iconTemplate.png'}")
    print(f"Created {assets_dir / 'tray_iconTemplate@2x.png'}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
