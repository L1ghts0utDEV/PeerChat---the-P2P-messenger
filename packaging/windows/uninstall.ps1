# Removes PeerChat. Your chats and keys (the .peerchat folder in your user folder) are NOT deleted.

$ErrorActionPreference = "Stop"

function Get-PeerChatProcesses {
    Get-CimInstance Win32_Process -Filter "Name = 'javaw.exe' OR Name = 'java.exe'" |
        Where-Object { $_.CommandLine -and ($_.CommandLine -match 'peerchat\.jar') }
}

try {
    $installDir = Join-Path $env:LOCALAPPDATA "PeerChat"
    $shortcutPath = Join-Path $env:APPDATA "Microsoft\Windows\Start Menu\Programs\PeerChat.lnk"
    $uninstallKey = "HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\PeerChat"

    while (Get-PeerChatProcesses) {
        Read-Host "PeerChat is running. Close it, then press Enter to continue"
    }

    Remove-Item -Force -ErrorAction SilentlyContinue $shortcutPath
    Remove-Item -Recurse -Force -ErrorAction SilentlyContinue $uninstallKey
    # everything except the uninstaller that is running right now
    if (Test-Path $installDir) {
        Get-ChildItem -Path $installDir -Force |
            Where-Object { $_.Name -notlike "uninstall.*" } |
            Remove-Item -Recurse -Force
    }

    Write-Host ""
    Write-Host "PeerChat is removed." -ForegroundColor Green
    Write-Host ("Your chats and keys are still in " + (Join-Path $env:USERPROFILE ".peerchat") + " (delete that folder yourself to remove them too).")
    Read-Host "Press Enter to close"

    # the folder itself goes a moment after this window closes
    $cleanup = '/c ping -n 3 127.0.0.1 >nul & rmdir /s /q "' + $installDir + '"'
    Start-Process -WindowStyle Hidden -FilePath "cmd.exe" -ArgumentList $cleanup
}
catch {
    Write-Host ("The removal stopped: " + $_.Exception.Message) -ForegroundColor Red
    Read-Host "Press Enter to close"
    exit 1
}
