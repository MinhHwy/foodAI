@echo off
title FoodAI - Starting...
powershell.exe -NoProfile -ExecutionPolicy Bypass -Command ^
  "Import-Module '%~dp0FoodAI-Launcher.psm1' -Force; Start-FoodAI"
pause
