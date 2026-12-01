# LanPhotoNAS Android

Kotlin/Jetpack Compose client foundation for LAN-only media backup.

## Toolchain

- JDK 17 or newer
- Android SDK 35
- minSdk 26, targetSdk 35
- Gradle Wrapper 8.9
- Kotlin 2.0.21
- Compose Material 3
- Coil + Coil Video
- Media3 ExoPlayer
- Room
- WorkManager
- OkHttp
- CameraX + Google ML Kit Barcode Scanning

Open the `android/` directory in Android Studio, or build from the repository:

```bash
cd android
ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :app:assembleDebug
```

Debug APK:

```text
android/app/build/outputs/apk/debug/app-debug.apk
```

Release builds ship only `arm64-v8a` and enable R8 minification plus resource
shrinking. The current signed APK is approximately 9.1 MB. Keep
`app/build/outputs/mapping/release/mapping.txt` with every published build for
future crash deobfuscation.

## Core structure

```text
android/app/src/main/java/com/lanphotonas/app/
├── NsdDiscoveryHelper.kt     # Single-shot _lanphoto._tcp discovery
├── LocalMediaScanner.kt      # MediaStore scan, streaming SHA256, backend sync
├── ChunkedUploader.kt        # 4 MiB chunks, 3 concurrent requests, resume
├── MainActivity.kt           # Compose navigation, permissions and delete request
├── MainViewModel.kt          # Permissions, media scan, servers and gallery
├── BackupViewModel.kt        # Ranked three-stage backup UI state
├── MediaDownloader.kt        # Save remote originals into the phone gallery
├── LanPhotoApplication.kt
├── core/AppContainer.kt
├── data/                     # Room index + confirmed backup records
├── network/BackendApi.kt     # OkHttp API and streaming URI range body
├── network/ConnectionManager.kt # HTTP health, reconnect and cached endpoint
├── network/AuthStore.kt      # JWT/current member persistence
├── ui/
│   ├── TimelineScreen.kt     # Unified local/remote timeline
│   ├── LoginScreen.kt        # Family member cards and PIN login
│   ├── ServerConfigScreen.kt # QR scanner + manual server configuration
│   ├── FolderListScreen.kt   # Two-column cloud folder cards + quick rule
│   ├── FolderDetailScreen.kt # Media grid for one archive folder
│   ├── MediaViewerScreen.kt  # Swipe viewer, Coil and Media3
│   ├── BackupCenterScreen.kt # Progress, speed, pause/resume, release
│   └── UnifiedMedia.kt       # Hash-based merge/group model
└── upload/
    ├── UploadManager.kt      # Round tags, 5-second speed window, ETA, retry lock
    ├── UploadScheduler.kt    # WorkManager request construction
    └── ChunkedUploadWorker.kt
```

## Network discovery

The four-level connection priority is:

1. Load `last_connected_url` and silently ping it with a 2-second timeout.
2. If unavailable, perform a one-shot `_lanphoto._tcp.` discovery.
3. If discovery is still running after 5 seconds, fade in `扫码连接` and
   `手动输入地址`; neither input is permanently visible on the timeline.
4. `ServerConfigScreen` provides a CameraX + ML Kit QR scanner and a validated
   IP/port fallback. Both persist an endpoint only after `/api/ping` succeeds.

Once the computer address and port resolve, `NsdManager` is stopped immediately.
`onServiceLost` is deliberately ignored: mDNS packet loss during saturated
Wi-Fi uploads is not treated as a connection failure.

`ConnectionManager` owns the global `Connected / Reconnecting / Disconnected`
StateFlow. Every successful business HTTP response resets the failure streak.
When no business request is active, it checks `/api/ping` every 15 seconds with
a 3-second timeout. Only three consecutive failures trigger `Reconnecting`;
the manager probes the cached direct address before starting another single-shot
mDNS discovery.

Manual `host`, `host:port`, or full HTTP URL input is retained in
SharedPreferences and remains available when mDNS is blocked by the network.
Cleartext HTTP is enabled because the service is LAN-only.

## Family accounts

- With no stored session, the app loads the public `/api/auth/users` cards and
  exchanges a selected member's PIN at `/api/auth/login`.
- The JWT and current member are persisted in SharedPreferences. OkHttp adds
  `Authorization: Bearer` to every request and clears the session on 401, which
  immediately returns the Compose UI to `LoginScreen`.
- Coil thumbnails, Media3 range streams and original downloads use an
  `access_token` query parameter in addition to Bearer-authenticated APIs.
- Switching accounts cancels WorkManager uploads, clears the in-memory upload
  queue and resets account-scoped Room backup marks. Every WorkManager request
  carries its owner `account_id`; a worker refuses to run after an account
  switch, preventing an old queue from uploading through a new member's token.

## Local media synchronization

The scanner:

1. Queries both `MediaStore.Images` and `MediaStore.Video`.
2. Requests `READ_MEDIA_IMAGES` and `READ_MEDIA_VIDEO` on Android 13+, with
   partial visual access support on Android 14+.
3. Computes SHA256 through a 1 MiB buffered `InputStream`; files are never
   loaded into a single `ByteArray`.
4. Reuses a stored hash when URI, size and modification date are unchanged.
5. Sends `/api/media/check_hashes` in batches of 500.

Room uses:

- `local_media_index`: all accessible local media and scan/hash state.
- `backed_up_media`: only hashes confirmed by the backend. This table is the
  safe source for a later `MediaStore.createDeleteRequest()` flow.

Backend fields use snake_case column names such as `file_hash`, `media_type`,
`file_size`, `date_taken`, and `backed_up_at`.

## Compose screens

### Unified timeline

- Loads the complete backend timeline in 200-item pages.
- Merges it with Room's local media index by lowercase `file_hash`.
- Remote records win when the same hash exists locally; confirmed backend
  records provide download and streaming URLs.
- Groups the merged set by local year/month/day.
- Uses Coil for remote WebP thumbnails and local MediaStore content URIs.
  `VideoFrameDecoder` provides local video thumbnails.
- Status badges distinguish local-only, backed-up-to-computer, online disk and
  offline disk items. Offline disk taps show the required disk-name prompt.

### Cloud folders

- The top gallery switch toggles between `时光轴` and `文件夹`.
- `FolderListScreen` uses a two-column grid with server-provided covers,
  counts, sizes and computer/disk/mixed storage badges.
- Selecting a card opens `FolderDetailScreen`; its media grid reuses the same
  full-screen Coil/Media3 viewer.
- The quick-create dialog posts a complete date-prefixed folder name, date
  range and `apply_immediately` value to `/api/rules`.

### Media viewer

- `HorizontalPager` supports left/right switching.
- Photos first render the lightweight thumbnail, then Coil silently loads the
  original at display resolution and replaces the thumbnail with a crossfade.
- Media3 `ExoPlayer` streams `/api/media/raw/{id}` directly. Media3's HTTP data
  source issues Range requests, so seeking large videos does not download the
  whole file again.
- Downloading a remote original inserts it into `Pictures/LanPhotoNAS` or
  `Movies/LanPhotoNAS` through MediaStore.

### Backup center

- Observes WorkManager by the shared upload tag.
- Every "start backup" action creates a new round tag, so completed records
  from the previous round are automatically excluded from the current list.
- `UploadManager` keeps task ordering as active uploads, waiting/failed tasks,
  then current-round completed tasks.
- A 5-second sliding byte window calculates aggregate MB/s and ETA. When the
  rate is not yet available the UI shows `计算中...`.
- Retry is gated by an `AtomicBoolean`; active workers ignore retry requests to
  prevent duplicate writes. Paused/failed/time-out states re-enqueue unfinished
  hashes through WorkManager and resume from backend `uploaded_chunks`.
- OkHttp uses 10-second connect and 20-second read/write timeouts. A timed-out
  request returns to WorkManager retry state without keeping the UI lock.
- Release-space candidates come only from `backed_up_media`, are revalidated
  against MediaStore, and are deleted through Android's
  `MediaStore.createDeleteRequest()` system confirmation dialog.

## Chunked upload protocol

`ChunkedUploader`:

- Calls `/api/upload/init` on every worker attempt.
- Handles `instant_completed`, `created`, and `resuming`.
- Uses exactly 4 MiB (`4 * 1024 * 1024`) chunks and `Semaphore(3)`.
- Opens each content URI with `ParcelFileDescriptor` and `FileChannel.position`.
- Streams 64 KiB blocks directly into OkHttp without allocating a full chunk.
- Retries transient network/5xx failures with exponential jitter.
- Calls `/api/upload/complete` only after every server-reported missing chunk
  succeeds.
- Treats server SHA256 mismatch as a permanent failure.

WorkManager uses `APPEND_OR_REPLACE` per file hash, a connected-network
constraint, exponential backoff, and a data-sync foreground service so large
videos can continue while the app is in the background. A lost response after
merge is safe: the next attempt receives `instant_completed`.

## App privacy

The client only talks to endpoints selected by NSD or by the user's manual
address. Thumbnails and original files from other applications are never sent
to an external service.

