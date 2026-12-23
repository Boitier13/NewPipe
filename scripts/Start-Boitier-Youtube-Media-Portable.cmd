@echo off
setlocal
rem Boitier Youtube Media - explicit portable profile; never import installed settings.
set "BOITIERTUBE_PORTABLE_ROOT=%~dp0"
"%~dp0Boitier Youtube Media.exe"
exit /b %errorlevel%
