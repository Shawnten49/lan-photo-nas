@echo off
setlocal EnableExtensions
cd /d "%~dp0"

where py >nul 2>nul
if errorlevel 1 (
    set "PYTHON_CMD=python"
) else (
    set "PYTHON_CMD=py -3.11"
)

echo [1/7] Validating release version
%PYTHON_CMD% scripts\version_tool.py validate
if errorlevel 1 goto :error
for /f "delims=" %%V in ('%PYTHON_CMD% scripts\version_tool.py version') do set "APP_VERSION=%%V"
for /f "delims=" %%B in ('%PYTHON_CMD% scripts\version_tool.py build') do set "APP_BUILD=%%B"
if not defined APP_VERSION goto :error
if not defined APP_BUILD goto :error

echo [2/7] Building Vue management UI
pushd web
call npm ci
if errorlevel 1 goto :error
call npm run build
if errorlevel 1 goto :error
popd

echo [3/7] Preparing Python build environment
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

echo [4/7] Preparing bundled ffmpeg.exe/ffprobe.exe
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

echo [5/7] Building Windows packages for version %APP_VERSION% ^(build %APP_BUILD%^)
python scripts\version_tool.py windows-version-file --output "build\windows-version-info.txt"
if errorlevel 1 goto :error
set "LANPHOTO_BUILD_MODE=onefile"
python -m PyInstaller --noconfirm --clean LanPhotoNAS.spec
if errorlevel 1 goto :error
copy /Y "dist\LanPhotoNAS.exe" "dist\LanPhotoNAS-%APP_VERSION%-windows-x64.exe" >nul
if errorlevel 1 goto :error

echo [6/7] Building folder package
set "LANPHOTO_BUILD_MODE=onedir"
python -m PyInstaller --noconfirm --clean LanPhotoNAS.spec
if errorlevel 1 goto :error
set "LANPHOTO_BUILD_MODE="

set "INNO_SETUP=%ProgramFiles(x86)%\Inno Setup 6\ISCC.exe"
if not exist "%INNO_SETUP%" set "INNO_SETUP=%ProgramFiles%\Inno Setup 6\ISCC.exe"
if not exist "%INNO_SETUP%" (
    for /f "delims=" %%I in ('where iscc.exe 2^>nul') do set "INNO_SETUP=%%I"
)
if exist "%INNO_SETUP%" (
    echo Building versioned Inno Setup installer
    "%INNO_SETUP%" /DAppVersion=%APP_VERSION% /DAppBuild=%APP_BUILD% "installers\windows\LanPhotoNAS.iss"
    if errorlevel 1 goto :error
) else (
    echo warning: Inno Setup 6 was not found; setup.exe was not generated.
)

echo Verifying Windows executable version metadata
powershell -NoProfile -Command "$paths=@('dist\LanPhotoNAS-%APP_VERSION%-windows-x64.exe','dist\LanPhotoNAS\LanPhotoNAS.exe','dist\LanPhotoNAS-%APP_VERSION%-setup.exe'); $expected='%APP_VERSION%.0'; foreach ($path in $paths) { if (Test-Path $path) { $v=(Get-Item $path).VersionInfo; Write-Host ($path + ': FileVersion=' + $v.FileVersion + ', ProductVersion=' + $v.ProductVersion); if ($v.FileVersion -ne $expected -or $v.ProductVersion -ne $expected) { throw ($path + ' version metadata does not match version.json') } } }"
if errorlevel 1 goto :error

echo [7/7] Build complete
echo Version: %APP_VERSION% ^(build %APP_BUILD%^)
echo EXE: %CD%\dist\LanPhotoNAS-%APP_VERSION%-windows-x64.exe
echo Folder: %CD%\dist\LanPhotoNAS\LanPhotoNAS.exe
if exist "%CD%\dist\LanPhotoNAS-%APP_VERSION%-setup.exe" echo Installer: %CD%\dist\LanPhotoNAS-%APP_VERSION%-setup.exe
exit /b 0

:error
echo Build failed.
exit /b 1
