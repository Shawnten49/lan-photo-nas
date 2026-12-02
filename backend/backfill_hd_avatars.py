from __future__ import annotations

import argparse
import asyncio
import json

from .database import close_db, init_db
from .face_avatar_service import backfill_hd_avatars


async def _run(batch_size: int) -> None:
    await init_db()
    try:
        result = await backfill_hd_avatars(batch_size=batch_size)
        print(json.dumps(result, ensure_ascii=False, indent=2))
    finally:
        await close_db()


def main() -> None:
    parser = argparse.ArgumentParser(
        description="Backfill LanPhotoNAS 256x256 HD face avatars."
    )
    parser.add_argument(
        "--batch-size",
        type=int,
        default=100,
        help="Number of face rows fetched per database batch.",
    )
    args = parser.parse_args()
    asyncio.run(_run(max(1, args.batch_size)))


if __name__ == "__main__":
    main()
