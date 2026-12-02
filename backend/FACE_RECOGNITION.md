# 人脸识别运行环境

LanPhotoNAS 的人脸检测、特征提取与人脸聚类依赖以下组件。版本号是当前
macOS 环境实测可运行的组合，尤其是 `onnxruntime-silicon` 不能与 NumPy 2.x
同时使用。

## macOS（Apple Silicon）

项目虚拟环境位于仓库根目录 `.venv`：

```bash
python3.11 -m venv .venv
source .venv/bin/activate
python -m pip install --upgrade pip setuptools wheel

python -m pip install \
  --index-url https://mirrors.aliyun.com/pypi/simple \
  --prefer-binary \
  onnxruntime-silicon==1.16.3 \
  numpy==1.26.4 \
  onnx==1.17.0 \
  "ml-dtypes<0.6" \
  scikit-learn \
  scikit-image \
  scipy \
  opencv-python-headless==4.11.0.86 \
  tqdm \
  requests

# InsightFace 的包元数据仍声明 onnxruntime/opencv-python。
# 使用 --no-deps 避免覆盖 Silicon ONNX 和 headless OpenCV。
python -m pip install --no-deps insightface==2.1
```

当前 macOS 实测版本：

```text
insightface==2.1
onnx==1.17.0
onnxruntime-silicon==1.16.3
numpy==1.26.4
opencv-python-headless==4.11.0.86
scikit-learn==1.9.1
scikit-image==0.26.0
scipy==1.17.1
ml-dtypes==0.5.4
```

可用 provider：

```text
CoreMLExecutionProvider
CPUExecutionProvider
```

## Windows

以下命令用于后续 Windows EXE 打包环境。必须使用 Python 3.11，并在与桌面打包
相同的虚拟环境中安装。

```powershell
py -3.11 -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install --upgrade pip setuptools wheel

# NVIDIA 显卡二选一
python -m pip install `
  --index-url https://pypi.tuna.tsinghua.edu.cn/simple `
  onnxruntime-gpu

# 无 NVIDIA 显卡时改用 DirectML，不能与 onnxruntime-gpu 同时安装
# python -m pip install `
#   --index-url https://pypi.tuna.tsinghua.edu.cn/simple `
#   onnxruntime-directml

python -m pip install `
  --index-url https://pypi.tuna.tsinghua.edu.cn/simple `
  --prefer-binary `
  numpy==1.26.4 `
  onnx==1.17.0 `
  "ml-dtypes<0.6" `
  scikit-learn `
  scikit-image `
  scipy `
  opencv-python-headless `
  tqdm `
  requests

# 避免 pip 再次引入普通 onnxruntime 和非 headless opencv-python
python -m pip install --no-deps insightface==2.1
```

如果 `insightface` 因缺少 C++ 编译环境失败，在 Python 3.11 x64 环境中下载对应的
`cp311-win_amd64.whl`，然后执行：

```powershell
python -m pip install --no-deps C:\Downloads\insightface-...-cp311-win_amd64.whl
```

`onnxruntime-gpu` 还需要与本机 NVIDIA 驱动匹配的 CUDA 和 cuDNN。没有 NVIDIA
显卡时使用 `onnxruntime-directml`。

## buffalo_l 离线模型

官方模型包：

```text
https://github.com/deepinsight/insightface/releases/download/v0.7/buffalo_l.zip
```

文件大小约 275 MiB，官方 Content-MD5：

```text
6c0e929fd3b6ab517170b732ced18c68
```

解压后的目录必须直接包含以下文件：

```text
buffalo_l/
├── 1k3d68.onnx
├── 2d106det.onnx
├── det_10g.onnx
├── genderage.onnx
└── w600k_r50.onnx
```

模型目录：

```text
macOS:
~/.insightface/models/buffalo_l/

Windows:
C:\Users\<用户名>\.insightface\models\buffalo_l\
```

Windows PowerShell 解压示例：

```powershell
$ModelRoot = Join-Path $HOME ".insightface\models"
New-Item -ItemType Directory -Force -Path $ModelRoot | Out-Null
Expand-Archive `
  -Path "$HOME\Downloads\buffalo_l.zip" `
  -DestinationPath $ModelRoot `
  -Force
```

如果国内网络访问 GitHub 较慢，可使用 Hugging Face 镜像下载完整模型文件，但必须
核对文件名和大小后放入上述目录。

## 启动验证

```bash
python - <<'PY'
from pathlib import Path
from insightface.app import FaceAnalysis
import onnxruntime as ort

print("providers:", ort.get_available_providers())
app = FaceAnalysis(
    name="buffalo_l",
    root=str(Path.home() / ".insightface"),
    providers=ort.get_available_providers(),
)
app.prepare(ctx_id=0, det_size=(640, 640))
print("models:", list(app.models.keys()))
PY
```

macOS 应看到 `CoreMLExecutionProvider` 和 `CPUExecutionProvider`；Windows
GPU 环境通常应看到 `CUDAExecutionProvider`，DirectML 环境应看到
`DmlExecutionProvider`。

## Windows EXE 打包注意事项

PyInstaller 需要额外收集 InsightFace、ONNX Runtime 的模型与动态库。后续修改
`LanPhotoNAS.spec` 时，应加入：

```python
from PyInstaller.utils.hooks import collect_data_files

hiddenimports = [
    "insightface",
    "insightface.app",
    "insightface.model_zoo",
    "onnxruntime",
    "cv2",
    "sklearn",
]

datas = collect_data_files("insightface")
```

`buffalo_l` 模型较大，建议首次运行时复制到用户数据目录，或通过安装器作为独立
可选资源部署，避免直接塞入主 EXE 后影响启动速度。
