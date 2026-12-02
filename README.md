# 📸 LanPhotoNAS


**LanPhotoNAS** 是一个专为个人与家庭设计的**纯局域网（无公网暴露）三级存储相册管理系统**。

它旨在解决手机存储空间焦虑，构建 **“手机（采集端） ➔ 电脑（热存储与处理中心） ➔ 外接移动硬盘（冷存储归档）”** 的安全数据流转闭环，兼顾了极致的局域网传输速度、隐私安全与离线浏览体验。

---

## ✨ 核心特性

### 1. 三级冷热存储与原子级迁移
* **热存储（电脑本地）**：手机拍摄的照片与视频自动归档至电脑本地，支持后台自动生成轻量级 WebP 缩略图（兼容 HEIC 与视频抽帧）。
* **冷存储（外接移动硬盘）**：支持通过写入 `.nas_disk_meta.json` 唯一标识识别多块移动硬盘，无视挂载盘符顺序变化。
* **原子级安全转移**：支持在 Web 后台按**文件夹/日期**一键将冷数据迁移至移动硬盘，严格执行 `复制 ➔ SHA256 哈希校验 ➔ 更新数据库状态 ➔ 删除电脑源文件` 事务流程，杜绝数据丢失。
* **元数据与源文件分离**：所有索引与缩略图均留存在电脑本地。**即使拔掉移动硬盘离线存放，手机 App 与 Web 端依然可以秒开浏览所有历史照片缩略图**。

### 2. 智能事件归档与文件夹视图
* **事件归档规则**：支持创建特定日期区间的归档任务（如 `20261120-北京旅游`，内置日期前缀自动识别与 15 天防误选保护），上传时自动归类，也支持对已入库照片进行事后重整理。
* **默认按月归档**：未命中特定事件规则的日常拍摄，自动按拍摄月份归档至 `YYYYMM` 文件夹（如 `202611`）。
* **双视图浏览**：手机端与 Web 端均支持**“统一时光轴”**与**“文件夹/专辑视图”**切换浏览。

### 3. 高性能多线程分片断点续传
* 针对大体积 4K 视频优化，Android 端采用 Kotlin 协程 + 3 线程并发分片（4MB/片）上传，支持断网自动恢复与 **SHA256 全局秒传防重**。
* **一键释放手机空间**：手机端自动比对云端已安全入库的文件，调用系统级 `MediaStore` 安全弹窗一键清理本地已备份媒体；预览时智能识别本地与云端状态，本地已存在则直接秒开本地原图，零冗余下载。

### 4. 零配置局域网发现与扫码秒连
* **四级连接策略**：`本地缓存秒连 ➔ mDNS (Zeroconf) 自动发现 ➔ Web 后台二维码扫码绑定 ➔ 手动输入 IP 兜底`，彻底解决跨频段、热点或代理环境下的连接痛点。

---

## 🏗 系统架构与数据流

```text
┌───────────────────┐      1. mDNS自动发现 / 扫码绑定       ┌──────────────────────────┐
│                   │ ◄──────────────────────────────────► │                          │
│   Android App     │      2. 多线程分片断点续传 (HTTP)      │   电脑服务端 (FastAPI)    │
│ (Kotlin/Compose)  │ ───────────────────────────────────► │   - SQLite 索引库         │
│                   │      3. 缩略图 & Range 视频流预览      │   - WebP 缩略图缓存库     │
└───────────────────┘ ◄─────────────────────────────────── │   - Vue 3 Web 管理后台    │
                                                           └────────────┬─────────────┘
                                                                        │
                                                           4. 原子级校验与冷热迁移
                                                                        ▼
                                                           ┌──────────────────────────┐
                                                           │   外接移动硬盘 (冷存储)    │
                                                           │   /Volumes/Disk_Name/    │
                                                           └──────────────────────────┘
```

---

## 📂 目录结构

```text
LanPhotoNAS/
├── README.md               # 项目说明文档
├── .gitignore              # Git 忽略配置（已排除 data/ 等个人隐私数据）
├── data/                   # 服务端数据统一存储目录（运行时自动生成）
│   ├── database.db         # SQLite 数据库
│   ├── thumbnails/         # WebP 缩略图缓存库（600px）
│   ├── temp/               # 多线程分片上传临时目录
│   └── pictures/           # 电脑本地热存储原图目录（按事件/月份归档）
├── backend/                # 后端服务：Python 3.11+ / FastAPI / SQLite / Pillow / FFmpeg
├── web/                    # Web 管理后台：Vue 3 (TS) / Vite / Tailwind CSS
└── android/                # Android 客户端：Kotlin / Jetpack Compose / Room / ExoPlayer
```

---

## 🚀 快速开始

### 前置依赖（桌面端服务）
确保电脑已安装 Python 3.11+、Node.js 18+ 以及 `ffmpeg`（用于视频抽帧与信息提取）：
```bash
brew install ffmpeg
```

### 1. 构建 Web 管理后台
```bash
cd web
npm install
npm run build
# 构建产物将输出至静态目录，由 FastAPI 统一托管访问
```

### 2. 启动 FastAPI 后端服务
```bash
cd backend
python3 -m venv venv
source venv/bin/activate
pip install -r requirements.txt

# 启动服务（默认监听局域网 0.0.0.0:8000）
uvicorn main:app --host 0.0.0.0 --port 8000
```
启动后，在电脑浏览器访问 `http://localhost:8000` 即可打开 Web 管理后台（接口文档位于 `http://localhost:8000/docs`）。

### 3. 编译 Android 客户端
1. 使用 **Android Studio** 打开 `android/` 目录。
2. 确保手机与电脑服务端处于同一局域网 Wi-Fi 下。
3. 运行或打包 Release APK（已配置 `arm64-v8a` 过滤与 R8 混淆瘦身，安装包约 **9.1MB**）。
4. 打开 App 自动发现电脑服务端，或点击 Web 后台右上角**“连接手机 App”**扫描二维码即可开始备份。

### 4. 人脸识别依赖（可选）

Apple Silicon macOS 使用 `onnxruntime-silicon`，Windows 根据硬件在
`onnxruntime-gpu` 与 `onnxruntime-directml` 中二选一。完整安装命令、
Python 3.11 wheel 处理方式、`buffalo_l` 离线模型目录和 PyInstaller 注意事项
见 [backend/FACE_RECOGNITION.md](backend/FACE_RECOGNITION.md)。

---

## 🖥 桌面客户端（macOS / Windows）

桌面版内置 FastAPI、Vue 静态页面以及 `ffmpeg` / `ffprobe`，启动后驻留系统托盘：

```bash
# macOS：生成 dist/LanPhotoNAS.app 和带版本号的 DMG
./.venv/bin/python scripts/generate_macos_icons.py
./build_mac.sh

# Windows：在 Windows 环境执行，生成带 PE 版本资源的 EXE；
# 如安装 Inno Setup 6，还会生成 setup.exe
build_win.bat
```

### 统一版本号

Android、macOS 和 Windows 的软件版本统一由根目录 `version.json` 控制：

```json
{
  "version": "0.8.21",
  "build": 44
}
```

- `version`：三端显示版本，写入 Android `versionName`、macOS
  `CFBundleShortVersionString` 和 Windows `FileVersion/ProductVersion`。
- `build`：写入 Android `versionCode` 和 macOS `CFBundleVersion`。
- Windows 文件版本使用四位格式，例如 `0.7.3.0`。
- 每次正式发布都必须递增 `build`，且不能复用低于历史版本的构建号。

发布前可先运行：

```bash
python scripts/version_tool.py validate
```

Windows 构建脚本会自动生成 `build/windows-version-info.txt`，并将版本资源
写入单文件 EXE、目录版 EXE 和 Inno Setup 安装包。Android 与 macOS 构建脚本
直接读取同一个 `version.json`。

构建前请将**自包含静态**的 FFmpeg 二进制放入 `bin/`：

- macOS：`bin/ffmpeg`、`bin/ffprobe`
- Windows：`bin/ffmpeg.exe`、`bin/ffprobe.exe`

macOS 构建脚本会拒绝链接 `/opt/homebrew` 或 `/usr/local` 动态库的 FFmpeg，以防生成仍需开发环境的伪独立包。

用户数据默认位于：

- macOS：`~/Library/Application Support/LanPhotoNAS/`
- Windows：`%LOCALAPPDATA%\LanPhotoNAS\`

可在该目录的 `settings.json` 中设置自定义存储根目录：

```json
{
  "storage_root": "D:\\LanPhotoNASData"
}
```

桌面入口支持单实例锁、托盘菜单、优雅停止 Uvicorn、macOS `LSUIElement` 状态栏模式，以及无控制台 Windows 启动。

macOS 图标生成脚本会读取 `assets/logo_raw.png`（不存在时从最高分辨率 ICO
提取），生成带 82% 安全边距的连续曲率应用图标、完整 `.iconset`、最终
`app_icon.icns`，以及透明底纯黑的 22/44 px 菜单栏模板图标。

## 🔑 离线商业授权

客户端内置 Ed25519 公钥，仅用于离线验签；私钥与发码工具保存在本地被 Git
完整忽略的 `tools/` 目录，不进入 Web、Android 或桌面安装包。

- 激活文件：用户数据目录下的 `license.key`，权限为 `0600`。
- 免费试用：最多入库 100 个媒体文件，浏览、播放、上传和本机自动归档保持开放。
- 专业版：解除媒体数量上限，并解锁移动硬盘冷归档与历史图库接管。
- `GET /api/license/status`：查询当前授权状态和全局媒体计数。
- `POST /api/license/activate`：提交 `license_key`，验签成功后立即持久化并解锁。
- Android 开始新一轮备份前会刷新授权状态并排除服务端已有哈希，只把
  `trial_limit - current_count` 个新文件加入 WorkManager 队列。
- `POST /api/upload/init` 与最终 `POST /api/upload/complete` 都保留 100 条
  FREE 上限检查，用于拦截旧队列或多设备造成的越界上传。

授权 API 与其他业务接口一样要求登录 Token。授权文件的签名被篡改或损坏时会
自动回退为 `FREE`，不会影响已有媒体文件的浏览。

## 🧠 本地人脸特征提取

- `POST /api/faces/scan` 在后台扫描当前成员所有
  `media_type=image AND face_scanned=0` 的媒体；管理员可通过
  `{"user_id": 2}` 指定其他家庭成员。
- `GET /api/faces/scan/status` 返回扫描进度、发现人脸数、无脸图片数、失败数，
  以及实际启用的 ONNX Runtime Provider。
- 人脸识别只读取电脑本地 WebP 缩略图，不依赖原图或外接移动硬盘在线状态。
- 无脸图片和成功提取的图片都会设置 `media_items.face_scanned=1`；读取或推理
  失败的图片保持 `0`，下次扫描时自动重试。
- 人脸框使用相对缩略图的 `0.0~1.0` 归一化坐标；512 维 float32 特征在写入
  `media_faces.embedding` 前执行 L2 归一化。
- 扫描完成后会立即从电脑原图裁剪 256×256 高清头像；原图位于离线移动硬盘时
  自动降级使用本地缩略图，并将 `is_hd_avatar` 保持为 `0` 以便下次重试。
- 高清头像存放于 `data/face_avatars/{user_id}/{face_id}.jpg`，人物接口直接返回
  `avatar_url`，Web 端不再执行封面头像裁剪。
- `POST /api/faces/cluster` 先按余弦相似度 `>=0.50` 做增量匹配，再使用
  `DBSCAN(eps=0.45, min_samples=2, metric="cosine")` 对剩余人脸冷聚类。
- `GET /api/faces/clusters` 查询人物封面、头像归一化坐标和人数，并支持
  `include_hidden=true`。
- 人物支持重命名、隐藏、合并、拆分新人物以及将误识别人脸永久标记为路人。
- 模型与跨平台依赖安装见
  [backend/FACE_RECOGNITION.md](backend/FACE_RECOGNITION.md)。

## 🌐 国际化（简体中文 / English）

管理端、Android、macOS 和 Windows 客户端共享根目录
`shared/i18n/zh.json` 与 `shared/i18n/en.json`。首次启动按系统语言选择：
中文环境使用 `zh`，其他环境统一回退到 `en`。

- Web 管理后台使用 `vue-i18n`，语言选择保存在 `localStorage`，并同步更新
  `<html lang>`、页面标题和 SEO 描述。
- Android 通过 Gradle assets 直接读取共享 JSON，语言选择保存在
  SharedPreferences；`values` / `values-zh-rCN` 负责应用名称、通知和权限说明。
- macOS/Windows 桌面托盘提供语言切换，偏好保存在用户数据目录的
  `settings.json`。
- macOS 通过 `en.lproj/InfoPlist.strings` 和
  `zh-Hans.lproj/InfoPlist.strings` 本地化系统隐私权限与显示名称。
- Windows 的 Inno Setup 安装器启动时提供 English / 简体中文选择，安装界面、
  快捷方式和启动项使用各自语言。

`landing-page/` 不在本阶段国际化范围内。

## 📦 AI 功能与桌面安装包

- 本地源码运行会动态检测 InsightFace 和 ONNX Runtime；依赖完整时启用人物相簿。
- PyInstaller 桌面包不内置 InsightFace、ONNX Runtime、scikit-learn、SciPy、
  `buffalo_l` 模型或其他大型 AI 依赖。
- 打包版继续保留 `/api/faces/*` 路由，但扫描与聚类返回明确的降级提示，
  人物列表和人物媒体查询返回空结果，不会产生 404。
- Web 通过 `GET /api/system/capabilities` 获取
  `{"face_recognition": bool}`，能力关闭时自动隐藏“人物相簿”入口。

## 🔒 隐私与安全说明
* 本项目设计初衷为**纯内网运行**，所有照片原图、缩略图及元数据均存储在个人设备中，不依赖任何第三方云服务。
* 若需将代码推送至公开仓库，请务必确认根目录 `.gitignore` 已包含 `data/`、`*.db`、`*.keystore` 等敏感条目。
