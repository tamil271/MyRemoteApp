@echo off
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0run-compatibility-matrix.ps1" %*
exit /b %ERRORLEVEL%
