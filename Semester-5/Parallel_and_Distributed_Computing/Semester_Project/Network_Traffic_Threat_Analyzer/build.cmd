@echo off
setlocal
pushd "%~dp0"
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0build.ps1"
set "ANALYZER_BUILD_RESULT=%ERRORLEVEL%"
popd
exit /b %ANALYZER_BUILD_RESULT%

