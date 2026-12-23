@echo off
setlocal
powershell.exe -NoProfile -File "%~dp0tools\Start-Training.ps1"
if errorlevel 1 pause
