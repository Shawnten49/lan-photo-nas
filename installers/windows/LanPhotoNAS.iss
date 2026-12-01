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
Name: "desktopicon"; Description: "Create a desktop shortcut"; GroupDescription: "Additional icons:"

[Run]
Filename: "{app}\{#AppExeName}"; Description: "Launch {#AppName}"; Flags: nowait postinstall skipifsilent
