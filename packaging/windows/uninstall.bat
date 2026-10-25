@echo off
rem Removes PeerChat. Your chats and keys are not deleted.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0uninstall.ps1"
