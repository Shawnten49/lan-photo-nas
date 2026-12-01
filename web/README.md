# LanPhotoNAS Web

Vue 3 + TypeScript + Vite + Tailwind CSS management UI for the FastAPI backend.

## Structure

```text
web/
├── package.json
├── vite.config.ts
├── tailwind.config.ts
├── public/favicon.svg
└── src/
    ├── api/                 # Axios client, typed endpoints, API error mapping
    ├── components/          # Shell, dashboard, gallery and job components
    ├── composables/         # Toast and background-job polling
    ├── router/              # Vue Router SPA routes
    ├── stores/              # Shared media stats and disk state
    ├── utils/               # Byte, date and grouping formatters
    ├── views/
    │   ├── DashboardView.vue
    │   ├── GalleryView.vue
    │   ├── LoginView.vue
    │   ├── MembersView.vue
    │   ├── ArchiveRulesView.vue
    │   └── LegacyImporterView.vue
    ├── App.vue
    ├── main.ts
    └── style.css
```

## Development

Start FastAPI on port 8000 first:

```bash
uvicorn backend.main:app --host 0.0.0.0 --port 8000
```

Then run Vite:

```bash
cd web
npm install
npm run dev
```

Vite proxies `/api` to `http://127.0.0.1:8000`. Override the proxy target with
`VITE_DEV_API_TARGET`.

## Production build

```bash
cd web
npm run build
```

The output is written to `web/dist/`. The FastAPI app automatically serves
`index.html`, hashed assets under `/assets`, and SPA fallback routes when that
directory exists at process startup. Restart FastAPI after creating the first
production build.

If the API is hosted on a different origin, set `VITE_API_BASE` before building:

```bash
VITE_API_BASE=http://192.168.1.10:8000 npm run build
```

The same-origin deployment used by FastAPI needs no environment variable.

## UI behavior

- The SPA stores the JWT and selected member locally, attaches
  `Authorization: Bearer` to every API request, and returns to member selection
  on HTTP 401. Media elements append the same token as `access_token` because
  native `<img>` and `<video>` requests cannot set custom headers.
- The top-bar phone action opens a QR binding modal. It reads active LAN IPv4
  addresses from `/api/system/network_info`, allows switching between detected
  interfaces, and encodes
  `{"protocol":"lanphoto","ip":"...","port":...,"name":"..."}` with
  `qrcode.vue`.
- Administrators can create family members and reset their PIN from the
  `家庭成员` page.
- Administrators can filter timeline, folder cards and archive rules by member.
  Folder identity is `(user_id, folder_name)`, so two members may own event
  folders with the same visible name.
- Dashboard aggregates counts and storage usage through `/api/media/stats`.
- Disk cards reflect `/api/disks`; registration writes the backend disk marker
  and never exposes `/Volumes` candidates as assumed storage.
- Gallery supports day/month grouping, storage filters, card selection,
  drag-box selection, whole day/month selection and paginated loading.
- Gallery has a folder tab backed by `/api/media/folders`; folder cards expose
  cover, item count, total size, storage distribution and whole-folder
  migration.
- Archive rule management creates non-overlapping date/date-range rules and can
  queue immediate physical sorting of matching computer-local files.
- Migration uses `/api/admin/migrate_to_disk` with the selected member's
  `user_id` where applicable and polls the durable job until
  every copy, SHA256 verification and database update finishes.
- Legacy importer uses `/api/admin/scan_legacy` and displays live processed,
  succeeded, failed and duplicate counts from the job response.
- Offline external media keeps its cached thumbnail visible and shows a gray
  offline badge. Opening unavailable raw media explains how to reconnect.

