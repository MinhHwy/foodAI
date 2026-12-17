@echo off
title FoodAI - Stopping...
powershell.exe -NoProfile -ExecutionPolicy Bypass -Command ^
  "Import-Module '%~dp0FoodAI-Launcher.psm1' -Force; Stop-FoodAI"
pause
