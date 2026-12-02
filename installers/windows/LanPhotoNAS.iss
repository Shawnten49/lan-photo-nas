#ifndef AppVersion
  #define AppVersion "0.0.0"
#endif

#ifndef AppBuild
  #define AppBuild "0"
#endif

#define AppName "LanPhotoNAS"
#define AppExeName "LanPhotoNAS.exe"

[Setup]
AppId={{8B0FD3C6-BED7-45A8-A537-55B4A3EE5E6F}
SourceDir=..\..
AppName={#AppName}
AppVersion={#AppVersion}
AppVerName={#AppName} {#AppVersion}
AppPublisher=LanPhotoNAS
AppCopyright=Copyright (C) 2026 LanPhotoNAS
DefaultDirName={localappdata}\Programs\{#AppName}
DefaultGroupName={#AppName}
DisableProgramGroupPage=yes
PrivilegesRequired=lowest
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
OutputDir=dist
OutputBaseFilename=LanPhotoNAS-{#AppVersion}-setup
SetupIconFile=assets\LanPhotoNAS.ico
Compression=lzma2/max
SolidCompression=yes
WizardStyle=modern
ShowLanguageDialog=yes
LanguageDetectionMethod=uilanguage
UninstallDisplayIcon={app}\{#AppExeName}
VersionInfoVersion={#AppVersion}.0
VersionInfoProductVersion={#AppVersion}.0
VersionInfoProductName={#AppName}
VersionInfoCompany=LanPhotoNAS
VersionInfoDescription=LanPhotoNAS {#AppVersion} Installer (build {#AppBuild})

[Files]
Source: "dist\{#AppExeName}"; DestDir: "{app}"; Flags: ignoreversion

[Icons]
Name: "{autoprograms}\{#AppName}"; Filename: "{app}\{#AppExeName}"
Name: "{autodesktop}\{#AppName}"; Filename: "{app}\{#AppExeName}"; Tasks: desktopicon

[Tasks]
Name: "desktopicon"; Description: "{cm:DesktopShortcut}"; GroupDescription: "{cm:AdditionalIcons}"

[Run]
Filename: "{app}\{#AppExeName}"; Description: "{cm:LaunchApp}"; Flags: nowait postinstall skipifsilent

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"
Name: "chinesesimplified"; MessagesFile: "compiler:Languages\ChineseSimplified.isl"

[CustomMessages]
english.DesktopShortcut=Create a desktop shortcut
english.AdditionalIcons=Additional icons:
english.LaunchApp=Launch LanPhotoNAS
chinesesimplified.DesktopShortcut=创建桌面快捷方式
chinesesimplified.AdditionalIcons=附加图标：
chinesesimplified.LaunchApp=启动 LanPhotoNAS
