; Inno Setup script for the PeerChat setup program (PeerChat-Setup-<version>.exe).
; It is built by .github/workflows/windows-installer.yml, which first builds target\peerchat.jar and a small Java
; runtime in build\runtime (made with jlink). That runtime is installed next to the jar, so the person who installs
; PeerChat does not need Java.
;
; To build it by hand on Windows: install Inno Setup 6, run "mvn -DskipTests package", make build\runtime the same
; way as the workflow does, then run: ISCC.exe /DMyAppVersion=<version> packaging\windows\peerchat.iss

#ifndef MyAppVersion
  #define MyAppVersion "0.0.0"
#endif
#define MyAppName "PeerChat"
#define MyAppUrl "https://github.com/L1ghts0utDEV/PeerChat---the-P2P-messenger"
; The program starts through javaw.exe of the bundled runtime (Java without a console window).
#define MyAppExe "{app}\runtime\bin\javaw.exe"

[Setup]
; Never change this id: Windows uses it to recognise an older PeerChat setup and update it.
AppId={{222A2055-12D9-4EDA-A0BB-B5A98E900F3E}
AppName={#MyAppName}
AppVersion={#MyAppVersion}
AppPublisher={#MyAppName}
AppPublisherURL={#MyAppUrl}
AppSupportURL={#MyAppUrl}
VersionInfoVersion={#MyAppVersion}
DefaultDirName={autopf}\{#MyAppName}
DisableProgramGroupPage=yes
; For the current user only, no administrator rights. "All users" works only from a command line:
; PeerChat-Setup-<version>.exe /ALLUSERS
PrivilegesRequired=lowest
PrivilegesRequiredOverridesAllowed=commandline
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
Compression=lzma2/max
SolidCompression=yes
WizardStyle=modern
SetupIconFile=peerchat.ico
UninstallDisplayIcon={app}\peerchat.ico
OutputDir=..\..\dist
OutputBaseFilename=PeerChat-Setup-{#MyAppVersion}
; Asks to close a running PeerChat when an update needs to replace its files.
CloseApplications=yes
RestartApplications=no

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"; Flags: unchecked

[InstallDelete]
; A newer runtime may have fewer files than the one before; start from an empty folder.
Type: filesandordirs; Name: "{app}\runtime"

[Files]
Source: "..\..\target\peerchat.jar"; DestDir: "{app}"; Flags: ignoreversion
Source: "..\..\build\runtime\*"; DestDir: "{app}\runtime"; Flags: ignoreversion recursesubdirs createallsubdirs
Source: "peerchat.ico"; DestDir: "{app}"; Flags: ignoreversion
Source: "..\..\LICENSE"; DestDir: "{app}"; Flags: ignoreversion
Source: "..\..\THIRD-PARTY-NOTICES.md"; DestDir: "{app}"; Flags: ignoreversion

[Icons]
Name: "{autoprograms}\{#MyAppName}"; Filename: "{#MyAppExe}"; Parameters: "--enable-native-access=ALL-UNNAMED -jar ""{app}\peerchat.jar"""; WorkingDir: "{app}"; IconFilename: "{app}\peerchat.ico"; Comment: "Chat with the devices at home, without internet or accounts"
Name: "{autodesktop}\{#MyAppName}"; Filename: "{#MyAppExe}"; Parameters: "--enable-native-access=ALL-UNNAMED -jar ""{app}\peerchat.jar"""; WorkingDir: "{app}"; IconFilename: "{app}\peerchat.ico"; Tasks: desktopicon

[Run]
Filename: "{#MyAppExe}"; Parameters: "--enable-native-access=ALL-UNNAMED -jar ""{app}\peerchat.jar"""; WorkingDir: "{app}"; Description: "{cm:LaunchProgram,{#MyAppName}}"; Flags: nowait postinstall skipifsilent

[Code]
const
  ScriptUninstallKey = 'Software\Microsoft\Windows\CurrentVersion\Uninstall\PeerChat';
  RunKey = 'Software\Microsoft\Windows\CurrentVersion\Run';

{ PeerChat could be installed before with install.bat (needs Java, lives in %LOCALAPPDATA%\PeerChat). This removes
  that version, so that PeerChat does not show up twice under Settings > Apps. Chats and keys are not touched, they
  are in the .peerchat folder of the user. }
procedure RemoveScriptInstall();
var
  OldDir, RunValue: String;
begin
  OldDir := ExpandConstant('{localappdata}\PeerChat');
  if RegKeyExists(HKCU, ScriptUninstallKey) then
    RegDeleteKeyIncludingSubkeys(HKCU, ScriptUninstallKey);
  if FileExists(OldDir + '\peerchat.jar') then
  begin
    DeleteFile(OldDir + '\peerchat.jar');
    DeleteFile(OldDir + '\peerchat.ico');
    DeleteFile(OldDir + '\uninstall.ps1');
    DeleteFile(OldDir + '\uninstall.bat');
    RemoveDir(OldDir);  { only works when the folder is empty }
    if FileExists(OldDir + '\peerchat.jar') then
      SuppressibleMsgBox('An older PeerChat is still running from ' + OldDir + '. Close it (tray icon, Quit) and run this setup again.', mbInformation, MB_OK, IDOK);
  end;
  { a "start at log in" entry of that version points to the files deleted above }
  if RegQueryStringValue(HKCU, RunKey, 'PeerChat', RunValue) then
    if Pos(Lowercase(OldDir + '\'), Lowercase(RunValue)) > 0 then
      RegDeleteValue(HKCU, RunKey, 'PeerChat');
end;

procedure CurStepChanged(CurStep: TSetupStep);
begin
  if CurStep = ssInstall then
    RemoveScriptInstall();
end;

{ "Start at log in" (Settings in PeerChat) writes a value into the Run key. It is removed with the program. }
procedure CurUninstallStepChanged(CurUninstallStep: TUninstallStep);
begin
  if CurUninstallStep = usUninstall then
    RegDeleteValue(HKCU, RunKey, 'PeerChat');
end;
