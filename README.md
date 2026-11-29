# LanPhotoNAS - 极简个人局域网三级存储相册系统

## 1. 项目愿景与核心痛点
本项目是一个仅运行在**本地局域网（无公网暴露）**的个人相册管理与冷热存储流转系统，旨在解决手机内存不足的问题，构建 **“手机（采集端） -> macOS 电脑（热存储/处理中心） -> 外接移动硬盘（冷存储归档）”** 的安全数据链路。

### 核心设计原则
1. **元数据与源文件分离**：所有照片/视频的索引信息与 WebP 轻量缩略图始终保存在 Mac 本地固定目录（`data/` 下）。**即使外接移动硬盘拔掉离线，手机 App 和 Web 端依然能秒开浏览所有历史照片的缩略图**。
2. **原子性冷热迁移**：文件从 Mac 迁移至移动硬盘必须严格执行 `复制 -> SHA256 哈希校验 -> 更新数据库路径 -> 删除 Mac 原文件` 的事务流程，严防数据丢失。
3. **局域网零配置发现**：通过 mDNS (`_lanphoto._tcp.local.`) 自动广播服务端地址，手机端无需手动配置 IP。
4. **家庭成员隔离**：媒体索引、上传任务、归档规则、原图目录与缩略图目录均按成员隔离；同一文件哈希可由不同成员分别入库，清理任一成员的缩略图不会影响其他成员。

---

## 2. 全栈技术栈与仓库结构

```text
LanPhotoNAS/
├── README.md               # 全局架构总览文档（本文件）
├── data/                   # 服务端本地数据统一存储目录（建议加入 .gitignore）
│   ├── database.db         # SQLite 数据库文件
│   ├── thumbnails/{username}/{year}/ # 各成员按年份隔离的 WebP 缩略图
│   ├── temp/               # 多线程分片上传临时目录
│   └── pictures/{username}/ # 各成员独立的热存储原图归档目录
├── backend/                # 服务端：Python 3.11+ / FastAPI / SQLite / Pillow / FFmpeg
├── web/                    # 管理后台：Vue 3 (TS) / Vite / Tailwind CSS (打包后由 FastAPI 托管)
└── android/                # 手机客户端：Kotlin / Jetpack Compose / Coroutines / WorkManager / Room
```

### 后台服务启停

```bash
# 默认 8000 端口
./start.sh

# 指定端口
./start.sh 9000
./start.sh --port 9000

# 指定端口并阻止 Mac 系统/磁盘空闲休眠
./start.sh 9000 -k
./start.sh -k --port 9000

# 停止当前后台服务
./stop.sh
```

`start.sh` 自动查找 Python 3.11+、写入 `.run/lanphotonas.pid`、输出日志到
`.run/lanphotonas.log`，并通过 `/api/health` 确认启动成功。`stop.sh` 会先验证
PID 确属本项目，再发送 `SIGTERM` 优雅停止。

如果 `.run` 下的 PID 文件意外丢失，`start.sh` 会根据监听端口、项目工作目录和
`uvicorn backend.main:app` 启动参数恢复 PID 文件；`stop.sh` 也会执行同样的安全
进程发现，避免出现“服务正在运行但 PID 文件不存在”时无法停服。

`-k` / `--keep-awake` 会启动 `caffeinate -ims -w <服务 PID>`，在 LanPhotoNAS
运行期间阻止系统空闲休眠和磁盘休眠。`caffeinate` 的 PID 记录在
`.run/lanphotonas.caffeinate.pid`，执行 `stop.sh` 时会同时结束该进程。

### Mac 服务端本地数据目录约定
所有服务端运行产生的数据统一存放在项目根目录下的 `data/` 文件夹中（后端代码应基于项目根目录动态解析相对路径，启动时自动检查并创建以下目录）：
- **SQLite 数据库**：`data/database.db`
- **缩略图缓存库**：`data/thumbnails/{username}/{year}/{file_hash}.webp`（统一为最大边 600px；`year` 来自媒体 `taken_at`）
- **分片上传临时目录**：`data/temp/{task_id}/`
- **默认热存储归档目录**：`data/pictures/{username}/{YYYYMM}/`
- **事件归档目录**：`data/pictures/{username}/{YYYYMMDD-事件名称}/`
- **历史兼容路径**：升级前的 `data/pictures/{YYYYMM}/...` 保持原位并可继续读取；后续整理或冷迁移时再进入成员目录。

---

## 3. 核心数据模型（SQLite Schema 契约）

前后端及移动端开发必须严格对齐以下核心表结构与枚举值：

### 3.1 `media_items`（媒体资产表）

| 字段名 | 类型 | 说明与约束 |
| :--- | :--- | :--- |
| `id` | INTEGER (PK) | 自增主键 |
| `user_id` | INTEGER (FK) | 所属成员，关联 `users.id` |
| `file_hash` | TEXT | 文件完整 SHA256 值；与 `user_id` 组成 `UNIQUE(user_id, file_hash)` |
| `file_name` | TEXT | 原始文件名 |
| `media_type` | TEXT | 枚举：`image` \| `video` |
| `taken_at` | DATETIME | 拍摄时间（优先级：EXIF拍摄时间 > 文件名日期 > 修改时间） |
| `width` / `height` | INTEGER | 原始分辨率 |
| `duration` | FLOAT | 视频时长（秒），图片为 0 |
| `storage_type` | TEXT | 枚举：`mac_local`（在Mac电脑上） \| `external_disk`（在移动硬盘上） |
| `disk_uuid` | TEXT (Nullable) | 若在移动硬盘上，关联 `storage_disks.disk_uuid` |
| `relative_path` | TEXT | 相对于存储根目录（`data/pictures/` 或硬盘挂载根目录）的相对路径（如 `wife/202611/IMG_001.jpg`） |
| `folder_name` | TEXT (Index) | 当前逻辑与物理归档文件夹，如 `202611` 或 `20261120-北京旅游` |
| `thumb_path` | TEXT | 相对于缩略图目录（`data/thumbnails/`）的 WebP 路径，固定为 `{username}/{year}/{file_hash}.webp` |
| `file_size` | INTEGER | 文件字节大小（Bytes） |
| `created_at` | DATETIME | 入库时间 |

### 3.2 `storage_disks`（外接移动硬盘表）

| 字段名 | 类型 | 说明与约束 |
| :--- | :--- | :--- |
| `disk_uuid` | TEXT (PK) | 系统生成的唯一 UUID，同时写入移动硬盘根目录的 `.nas_disk_meta.json` |
| `disk_name` | TEXT | 用户自定义的硬盘别名（如 `1号冷备盘-2020至2025`） |
| `mount_path` | TEXT | 当前在 macOS `/Volumes/` 下的挂载路径（动态扫描更新） |
| `is_online` | BOOLEAN | 当前是否已接入 Mac 并挂载 |
| `last_seen_at` | DATETIME | 最后一次检测到在线的时间 |

### 3.3 `upload_tasks`（多线程分片断点续传表）

| 字段名 | 类型 | 说明与约束 |
| :--- | :--- | :--- |
| `task_id` | TEXT (PK) | 上传任务 UUID |
| `user_id` | INTEGER (FK) | 任务所属成员，关联 `users.id` |
| `file_hash` | TEXT | 目标文件 SHA256 |
| `file_name` | TEXT | 目标文件名 |
| `total_size` | INTEGER | 文件总字节数 |
| `chunk_size` | INTEGER | 单个分片大小（默认 `4194304`，即 4MB） |
| `uploaded_chunks` | TEXT (JSON) | 已成功接收的分片索引列表，如 `[0, 1, 2]` |
| `status` | TEXT | 枚举：`uploading` \| `merging` \| `completed` \| `failed` |

### 3.4 `archive_rules`（日期事件归档规则）

| 字段名 | 类型 | 说明与约束 |
| :--- | :--- | :--- |
| `id` | INTEGER (PK) | 自增主键 |
| `user_id` | INTEGER (FK) | 规则所属成员；`UNIQUE(user_id, folder_name)` |
| `folder_name` | TEXT | 日期事件文件夹名，如 `20261120-北京旅游` |
| `start_date` | DATE | 规则开始日期 |
| `end_date` | DATE | 规则结束日期，单日规则与开始日期相同 |
| `created_at` | DATETIME | 规则创建时间 |

### 3.5 `users`（家庭成员）

| 字段名 | 类型 | 说明与约束 |
| :--- | :--- | :--- |
| `id` | INTEGER (PK) | 自增主键 |
| `username` | TEXT (UNIQUE) | 英文目录标识，如 `wife` |
| `display_name` | TEXT | 界面显示昵称 |
| `password_hash` | TEXT | Scrypt 哈希后的 PIN/密码 |
| `is_admin` | BOOLEAN | 是否可维护成员、扫描历史和执行冷迁移 |
| `created_at` | DATETIME | 创建时间 |

---

## 4. 核心业务流程与 API 契约规范

### 4.1 多线程分片断点续传协议
除健康检查、成员列表、登录和静态页面外，业务 API 均要求
`Authorization: Bearer <JWT>`。图片和视频资源 URL 额外允许
`access_token` 查询参数，供浏览器 `<img>/<video>`、Coil 与 ExoPlayer 使用。
1. **初始化 (`POST /api/upload/init`)**：
   - 请求：`{ file_hash, file_name, total_size, chunk_size, taken_at }`
   - 响应：
     - 已存在完整文件：`{ status: "instant_completed", media_id: 123 }`（触发手机端秒传）
     - 存在未完成任务：`{ status: "resuming", task_id: "...", uploaded_chunks: [0, 1, ...] }`
     - 新建任务：`{ status: "created", task_id: "...", uploaded_chunks: [] }`
2. **并发分片上传 (`POST /api/upload/chunk`)**：
   - 支持客户端使用 3~4 线程并发上传不同 `chunk_index` 的二进制流。
   - 后端将分片写入 `data/temp/{task_id}/{chunk_index}.part`，需加线程锁安全更新 SQLite 中的 `uploaded_chunks`。
3. **合并与校验 (`POST /api/upload/complete`)**：
   - 后端按序拼接 `.part` 文件，校验合并后的文件 SHA256 必须等于 `file_hash`。
   - 根据 `taken_at` 计算年份，自动创建 `data/thumbnails/{username}/{year}/`，生成 `{username}/{year}/{file_hash}.webp` 缩略图（图片兼容苹果 `.heic`，视频调用 `ffmpeg` 抽帧），根据当前成员日期规则将原文件移入 `data/pictures/{username}/{folder_name}/`，并将上述相对路径写入 `media_items.thumb_path`。

### 4.2 原图/视频流式访问与离线硬盘处理 (`GET /api/media/raw/{media_id}`)
- 必须支持 HTTP `Range` 请求头（`206 Partial Content`），保证 Android 端 `ExoPlayer` 流畅拖拽播放大体积 4K 视频。
- **离线硬盘状态码约定**：若该媒体 `storage_type == "external_disk"` 且对应 `disk_uuid` 的 `is_online == False`，接口直接返回 **`HTTP 428 Precondition Required`**，并在 JSON Body 中返回 `{ "error": "disk_offline", "disk_name": "1号冷备盘" }`，供客户端弹出友好提示。
- **Android 连接心跳**：`GET /api/ping` 返回 `{"status":"pong"}`，仅用于局域网连接健康检查，不要求登录。

### 4.3 手机端“一键释放空间”安全机制
- 手机端调用 `POST /api/media/check_hashes` 传入本地相册哈希数组，后端返回已安全入库的哈希集合。
- 手机端仅允许清理**本地存在 且 后端确认已入库**的文件，且必须通过 Android 原生 `MediaStore.createDeleteRequest()` 唤起系统级授权弹窗执行删除。

### 4.4 日期事件归档

- `POST /api/rules` 创建单日或日期区间规则；`apply_immediately=true` 时后台物理整理默认月份目录中的 Mac 本地文件。
- `GET /api/rules` 查询规则。
- `GET /api/media/folders` 聚合文件夹封面、数量、大小及存储位置分布。
- `GET /api/media/timeline?folder_name=...` 查询指定文件夹媒体。
- `POST /api/admin/migrate_to_disk` 支持通过 `folder_name` 将整个文件夹迁移到移动硬盘根目录下的同名文件夹。
- 冷迁移目标固定为 `/{disk_mount_path}/{username}/{folder_name}/`。

### 4.5 手机连接与跨网段兜底

- `GET /api/system/network_info` 返回当前 Mac 活跃局域网 IPv4、配置端口和设备名，
  过滤回环、Docker 及常见 VPN/代理虚拟网卡。
- Web 后台使用该地址生成协议为 `lanphoto` 的 JSON 二维码。
- Android 启动时优先用缓存地址在 2 秒内请求 `/api/ping`；失败后执行一次性
  `_lanphoto._tcp.local.` 扫描，并在 5 秒仍无结果时显示扫码/手动输入入口。
- 主界面不常驻 IP 输入框；“服务器连接”设置页始终提供扫码和手动配置。

---

## 5. 给 AI 编程助手的开发约束
- **路径解析规范**：后端代码中涉及 `data/` 的路径操作，必须通过 `pathlib.Path(__file__).resolve()` 向上定位到项目根目录 `LanPhotoNAS/data/`，严禁使用硬编码绝对路径或依赖终端启动位置（CWD）的脆弱相对路径。
- **并发与锁**：SQLite 在高并发分片写入时容易触发 `database is locked`，后端需开启 SQLite `WAL` 模式，并在更新分片状态时使用异步锁（`asyncio.Lock`）。
- **macOS 兼容性**：扫描 `/Volumes/` 时需自动过滤 `Macintosh HD`、`Recovery`、`Preboot`、`VM` 等系统卷；调用 `ffmpeg` 和 `pillow-heif` 时需做好异常捕获，防止单个损坏文件阻塞批量扫描。
- **内存安全**：Android 端计算大视频 SHA256 及读取分片时，严禁将整个文件一次性读入 `ByteArray`，必须使用 `InputStream` 缓冲区或 `FileChannel` 分块流式处理。
- **缩略图清理边界**：任何失败回滚或未来媒体删除逻辑只能删除当前媒体对应的 `{username}/{year}/{file_hash}.webp`。即使不同成员拥有同一 `file_hash`，也不得跨成员删除缩略图。
