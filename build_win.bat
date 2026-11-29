@echo off
setlocal EnableExtensions
cd /d "%~dp0"

echo [1/6] Building Vue management UI
pushd web
call npm ci
if errorlevel 1 goto :error
call npm run build
if errorlevel 1 goto :error
popd

where py >nul 2>nul
if errorlevel 1 (
    set "PYTHON_CMD=python"
) else (
    set "PYTHON_CMD=py -3.11"
)

echo [2/6] Preparing Python build environment
if exist "venv\Scripts\python.exe" (
    set "BUILD_VENV=venv"
) else (
    set "BUILD_VENV=.build-venv"
)
if not exist "%BUILD_VENV%\Scripts\python.exe" (
    %PYTHON_CMD% -m venv "%BUILD_VENV%"
    if errorlevel 1 goto :error
)
call "%BUILD_VENV%\Scripts\activate.bat"
python -m pip install --upgrade pip
if errorlevel 1 goto :error
python -m pip install -r requirements-desktop.txt
if errorlevel 1 goto :error

echo [3/6] Preparing bundled ffmpeg.exe/ffprobe.exe
if not exist "backend\bin" mkdir "backend\bin"
if not exist "backend\bin\ffmpeg.exe" (
    if defined FFMPEG_EXE (
        copy /Y "%FFMPEG_EXE%" "backend\bin\ffmpeg.exe" >nul
    ) else (
        for /f "delims=" %%I in ('where ffmpeg.exe 2^>nul') do (
            copy /Y "%%I" "backend\bin\ffmpeg.exe" >nul
            goto :ffmpeg_ready
        )
    )
)
:ffmpeg_ready
if not exist "backend\bin\ffmpeg.exe" (
    echo error: ffmpeg.exe was not found. Set FFMPEG_EXE or place it in backend\bin\ffmpeg.exe.
    goto :error
)

if not exist "backend\bin\ffprobe.exe" (
    if defined FFPROBE_EXE (
        copy /Y "%FFPROBE_EXE%" "backend\bin\ffprobe.exe" >nul
    ) else (
        for /f "delims=" %%I in ('where ffprobe.exe 2^>nul') do (
            copy /Y "%%I" "backend\bin\ffprobe.exe" >nul
            goto :ffprobe_ready
        )
    )
)
:ffprobe_ready
if not exist "backend\bin\ffprobe.exe" (
    echo error: ffprobe.exe was not found. Set FFPROBE_EXE or place it in backend\bin\ffprobe.exe.
    goto :error
)

echo [4/6] Building single-file package
set "LANPHOTO_BUILD_MODE=onefile"
python -m PyInstaller --noconfirm --clean LanPhotoNAS.spec
if errorlevel 1 goto :error

echo [5/6] Building folder package
set "LANPHOTO_BUILD_MODE=onedir"
python -m PyInstaller --noconfirm --clean LanPhotoNAS.spec
if errorlevel 1 goto :error
set "LANPHOTO_BUILD_MODE="

echo [6/6] Build complete
echo EXE: %CD%\dist\LanPhotoNAS.exe
echo Folder: %CD%\dist\LanPhotoNAS\LanPhotoNAS.exe
exit /b 0

:error
echo Build failed.
exit /b 1
