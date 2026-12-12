# Installs PeerChat for the current Windows user. No administrator rights are needed.
# Start it by double-clicking install.bat, which sits next to this file.

$ErrorActionPreference = "Stop"

function Fail($text) {
    Write-Host ""
    Write-Host $text -ForegroundColor Red
    Read-Host "Press Enter to close"
    exit 1
}

function Get-JavaMajor($javaExe) {
    $text = & {
        $ErrorActionPreference = "Continue"
        & $javaExe -version 2>&1 | Out-String
    }
    if ($text -match 'version "(\d+)') { return [int]$Matches[1] }
    return 0
}

# Looks for javaw.exe (Java without a console window) of Java 21 or newer.
function Find-Javaw {
    $candidates = @()
    if ($env:JAVA_HOME) { $candidates += (Join-Path $env:JAVA_HOME "bin\javaw.exe") }
    $onPath = Get-Command javaw.exe -ErrorAction SilentlyContinue
    if ($onPath) { $candidates += $onPath.Source }
    $installed = Get-ChildItem -Path (Join-Path $env:ProgramFiles "*\*\bin\javaw.exe") -ErrorAction SilentlyContinue |
        Sort-Object FullName -Descending
    foreach ($item in $installed) { $candidates += $item.FullName }
    foreach ($candidate in $candidates) {
        if (-not (Test-Path $candidate)) { continue }
        # Oracle's Java installer puts a small stub in "Common Files\Oracle\Java" on the PATH. A shortcut that points
        # at it makes Windows show a second taskbar icon, so the real javaw.exe is used instead.
        if ($candidate -like "*\Common Files\Oracle\Java\*") { continue }
        $java = Join-Path (Split-Path $candidate) "java.exe"
        if ((Test-Path $java) -and ((Get-JavaMajor $java) -ge 21)) { return $candidate }
    }
    return $null
}

function Get-PeerChatProcesses {
    Get-CimInstance Win32_Process -Filter "Name = 'javaw.exe' OR Name = 'java.exe'" |
        Where-Object { $_.CommandLine -and ($_.CommandLine -match 'peerchat\.jar') }
}

try {
    $here = Split-Path -Parent $MyInvocation.MyCommand.Path
    $installDir = Join-Path $env:LOCALAPPDATA "PeerChat"
    $shortcutPath = Join-Path $env:APPDATA "Microsoft\Windows\Start Menu\Programs\PeerChat.lnk"
    $uninstallKey = "HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\PeerChat"

    # the program file: next to this script, or the one Maven built in the project folder
    $jar = $null
    foreach ($candidate in @((Join-Path $here "peerchat.jar"), (Join-Path $here "..\..\target\peerchat.jar"))) {
        if (Test-Path $candidate) { $jar = (Resolve-Path $candidate).Path; break }
    }
    if (-not $jar) {
        Fail "peerchat.jar was not found. Put it next to install.bat, or build it first with: mvn package -DskipTests"
    }

    $javaw = Find-Javaw
    if (-not $javaw) {
        Fail "PeerChat needs Java 21 or newer, and none was found. Install it (for example Temurin 21 from https://adoptium.net), then run this again."
    }

    while (Get-PeerChatProcesses) {
        Read-Host "PeerChat is running. Close it, then press Enter to continue"
    }

    New-Item -ItemType Directory -Force -Path $installDir | Out-Null
    $installedJar = Join-Path $installDir "peerchat.jar"
    Copy-Item -Force $jar $installedJar
    foreach ($name in @("peerchat.ico", "uninstall.ps1", "uninstall.bat")) {
        Copy-Item -Force (Join-Path $here $name) (Join-Path $installDir $name)
    }
    $icon = Join-Path $installDir "peerchat.ico"

    # Start menu entry. The Java location is stored in it, so run this installer again after changing Java.
    $shell = New-Object -ComObject WScript.Shell
    $link = $shell.CreateShortcut($shortcutPath)
    $link.TargetPath = $javaw
    $link.Arguments = '--enable-native-access=ALL-UNNAMED -jar "' + $installedJar + '"'
    $link.WorkingDirectory = $installDir
    $link.IconLocation = $icon
    $link.Description = "Chat with the devices at home, without internet or accounts"
    $link.Save()

    # entry under Settings > Apps, so that PeerChat can be removed from there
    New-Item -Path $uninstallKey -Force | Out-Null
    $uninstallCommand = '"' + (Join-Path $installDir "uninstall.bat") + '"'
    New-ItemProperty -Path $uninstallKey -Name "DisplayName" -Value "PeerChat" -PropertyType String -Force | Out-Null
    New-ItemProperty -Path $uninstallKey -Name "Publisher" -Value "PeerChat" -PropertyType String -Force | Out-Null
    New-ItemProperty -Path $uninstallKey -Name "InstallLocation" -Value $installDir -PropertyType String -Force | Out-Null
    New-ItemProperty -Path $uninstallKey -Name "DisplayIcon" -Value $icon -PropertyType String -Force | Out-Null
    New-ItemProperty -Path $uninstallKey -Name "UninstallString" -Value $uninstallCommand -PropertyType String -Force | Out-Null
    New-ItemProperty -Path $uninstallKey -Name "NoModify" -Value 1 -PropertyType DWord -Force | Out-Null
    New-ItemProperty -Path $uninstallKey -Name "NoRepair" -Value 1 -PropertyType DWord -Force | Out-Null

    Write-Host ""
    Write-Host "PeerChat is installed." -ForegroundColor Green
    Write-Host "  Start it from the Start menu (search for PeerChat)."
    Write-Host "  The first time, Windows Firewall asks whether Java may use the network: allow it on private networks,"
    Write-Host "  otherwise the other devices cannot reach this computer."
    Read-Host "Press Enter to close"
}
catch {
    Fail ("The installation stopped: " + $_.Exception.Message)
}
