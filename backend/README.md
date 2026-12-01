# LanPhotoNAS Backend

## Structure

```text
backend/
├── requirements.txt
├── config.py            # Project-root-relative paths and runtime settings
├── database.py          # Async SQLAlchemy engine, Session, SQLite PRAGMAs
├── models.py            # SQLite schema contract and enum checks
├── schemas.py           # FastAPI request/response models
├── auth.py              # JWT dependency and Bearer/媒体查询 Token 验证
├── password_utils.py    # Scrypt PIN/password hashing
├── services.py          # Shared service instances
├── disk_manager.py      # /Volumes scan, marker file, online-state refresh
├── media_processor.py   # EXIF/date extraction and WebP thumbnails
├── archive_service.py   # Date rules, folder resolution and physical sorting
├── upload_service.py    # Chunk merge, SHA256 verification, archive transaction
├── admin_service.py     # Legacy scan, safe migration, durable job progress
├── mdns.py              # _lanphoto._tcp.local. advertisement
├── routers/
│   ├── upload.py
│   ├── media.py
│   ├── admin.py
│   ├── rules.py
│   └── auth.py
└── main.py              # FastAPI lifespan, disk routes, router registration
```

## Requirements

- Python 3.11 or newer
- macOS and Windows desktop hosting
- `ffmpeg` and `ffprobe`
- `psutil` (installed from `requirements.txt`) for active LAN interface discovery
- A filesystem that lets the service create a hidden file in each registered
  external volume

```bash
python3.11 -m venv .venv
source .venv/bin/activate
pip install -r backend/requirements.txt
uvicorn backend.main:app --host 0.0.0.0 --port 8000
```

The Vue management UI lives in `../web`. Build it with
`cd web && npm run build`; FastAPI then serves `web/dist` and SPA fallback
routes directly. See `web/README.md` for development proxy settings.

The service creates all runtime directories and the SQLite schema on startup.
Data paths are resolved from the repository, not from the current working
directory:

```text
data/
├── database.db
├── pictures/<username>/YYYYMM/
├── pictures/<username>/YYYYMMDD-事件名/
├── temp/<task_id>/
└── thumbnails/<username>/<year>/<sha256>.webp
```

## API

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/ping` | Unauthenticated minimal LAN heartbeat (`{"status":"pong"}`) |
| `GET` | `/api/system/network_info` | Active private IPv4 addresses, port, device name, OS type and storage root |
| `GET` | `/api/auth/users` | Public family-member cards (`id`, `username`, `display_name`) |
| `POST` | `/api/auth/login` | Validate PIN and issue a long-lived JWT |
| `GET` | `/api/auth/me` | Return the current authenticated member |
| `POST` | `/api/auth/users` | Admin creates a family member |
| `PATCH` | `/api/auth/users/{id}/password` | Admin resets a member PIN |
| `POST` | `/api/upload/init` | Create or resume a upload task; return an instant-complete result when the hash exists |
| `POST` | `/api/upload/chunk` | Multipart upload of `task_id`, `chunk_index`, and `file` |
| `POST` | `/api/upload/complete` | Merge, validate SHA256, archive, and generate thumbnails |
| `POST` | `/api/media/check_hashes` | Return hashes already safely stored in the library |
| `GET` | `/api/media/timeline` | Paginated timeline with year/month/day and storage filters |
| `GET` | `/api/media/folders` | Folder cover/count/size/storage aggregation |
| `GET` | `/api/media/stats` | Dashboard counts and per-storage byte totals |
| `GET` | `/api/media` | Paginated media metadata |
| `GET` | `/api/media/thumbnail/{media_id}` | Locally cached WebP thumbnail |
| `GET` | `/api/media/raw/{media_id}` | Raw image/video stream with single-byte-range support |
| `POST` | `/api/admin/scan_legacy` | Start an asynchronous legacy-directory scan |
| `POST` | `/api/admin/migrate_to_disk` | Start an asynchronous safe migration |
| `GET` | `/api/admin/jobs/{job_id}` | Query scan or migration progress |
| `POST` | `/api/rules` | Create a date/event archive rule |
| `GET` | `/api/rules` | List archive rules |
| `GET` | `/api/disks` | Refresh and list registered disks |
| `GET` | `/api/disks/candidates` | List non-system entries under `/Volumes` |
| `POST` | `/api/disks/register` | Write `.nas_disk_meta.json` and register a disk |

Example disk registration:

```bash
curl -X POST http://127.0.0.1:8000/api/disks/register \
  -H 'Authorization: Bearer <token>' \
  -H 'Content-Type: application/json' \
  -d '{"mount_path":"/Volumes/MyPassport","disk_name":"1号冷备盘"}'
```

Chunk uploads are multipart requests:

```bash
curl -X POST http://127.0.0.1:8000/api/upload/chunk \
  -H 'Authorization: Bearer <token>' \
  -F task_id='<task uuid>' \
  -F chunk_index=0 \
  -F file=@chunk-0.part
```

`POST /api/upload/complete` also uses the multipart form field `task_id`.

Timeline filters:

```text
GET /api/media/timeline?page=1&page_size=50&year=2026&month=11&day=20&storage_type=all
```

Start a legacy scan:

```bash
curl -X POST http://127.0.0.1:8000/api/admin/scan_legacy \
  -H 'Content-Type: application/json' \
  -d '{"path":"/Users/me/Pictures/OldLibrary"}'
```

Migrate selected media by IDs or by year/month:

```bash
curl -X POST http://127.0.0.1:8000/api/admin/migrate_to_disk \
  -H 'Authorization: Bearer <token>' \
  -H 'Content-Type: application/json' \
  -d '{"disk_uuid":"<disk uuid>","user_id":2,"media_ids":[12,13,14]}'

curl -X POST http://127.0.0.1:8000/api/admin/migrate_to_disk \
  -H 'Content-Type: application/json' \
  -d '{"disk_uuid":"<disk uuid>","year":2025,"month":11}'

curl http://127.0.0.1:8000/api/admin/jobs/<job id>
```

## Runtime behavior

- On first startup, an empty `users` table receives `default / 默认成员 / PIN 1234`
  as administrator. Legacy media, rules and upload tasks are rebuilt with a
  non-null `user_id` and assigned to that account. Historical files stay in
  their old `pictures/YYYYMM/` locations and remain readable.
- Media uniqueness is `UNIQUE(user_id, file_hash)`. Two members can therefore
  back up the same original independently. Thumbnails are stored at
  `thumbnails/<username>/<year>/<sha256>.webp`, where `<year>` comes from
  `media_items.taken_at`. Cleanup remains member- and year-scoped even when the
  content hash is identical.
- All media/upload/rule queries and writes are scoped by the JWT owner.
  Administrators may add `user_id` to media/folder/rule/migration requests for
  member filtering; omitting it on listing endpoints selects all members.
- SQLite uses WAL, a 30-second busy timeout, foreign keys, and per-task
  `asyncio.Lock` instances for chunk-state updates.
- Take-time priority is embedded EXIF `DateTimeOriginal` (or video creation
  metadata) first, filename date second, and file modification time last.
- Uploads default to `pictures/<username>/YYYYMM/`. Matching non-overlapping
  archive rules override the target folder with a validated `YYYYMMDD-event`
  name under the same member directory.
- Rule creation with `apply_immediately` moves matching computer-local files that
  are still in their default month folder and updates both `relative_path` and
  `folder_name`.
- Startup migration links legacy and previous member-level thumbnails into the
  canonical member/year directory, updates `media_items.thumb_path`, and
  removes only the superseded path after the database transaction commits.
- Images are oriented from EXIF and resized to a maximum 600 px edge as WebP.
  HEIC/HEIF support is enabled through `pillow-heif`.
- Videos are probed with `ffprobe`; a frame at one second is extracted with
  `ffmpeg`. If the installed ffmpeg lacks a WebP encoder, the frame is written
  as PNG and converted to WebP with Pillow.
- mDNS advertises `_lanphoto._tcp.local.` with `device_name` and `version`
  properties. `LANPHOTO_PORT` must match the actual Uvicorn port.
- A background scan refreshes online state and changed mount paths every 30
  seconds. The interval can be overridden with
  `LANPHOTO_DISK_SCAN_INTERVAL`.
- Run one Uvicorn worker. The in-process locks coordinate concurrent chunk
  requests, while SQLite remains the durable source of task state.
- `admin_jobs` is an auxiliary table for durable operation progress; it does
  not change the three core schema contracts.
- Computer-local legacy files are indexed through
  `data/pictures/_legacy/<hash-prefix>/` symlinks so the original directory is
  not moved during scanning. A later successful migration copies and verifies
  the real file before removing both the catalog symlink and legacy source.
- Migration writes a temporary file in the target directory, compares source,
  temporary-file, and final-target SHA256 values, atomically renames the file,
  commits the database update, and only then deletes the computer source.
- Offline external media returns HTTP `428` with
  `{"error":"disk_offline","disk_name":"..."}`.

