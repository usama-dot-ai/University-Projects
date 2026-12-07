@echo off
setlocal
pushd "%~dp0"
call build.cmd
if errorlevel 1 (popd & exit /b 1)
if exist "%SystemRoot%\System32\Npcap\wpcap.dll" set "PATH=%SystemRoot%\System32\Npcap;%PATH%"
java "-Djava.library.path=%CD%\cuda" -cp "build;lib\*" com.networkthreatanalyzer.ui.Dashboard
set "ANALYZER_RUN_RESULT=%ERRORLEVEL%"
popd
exit /b %ANALYZER_RUN_RESULT%
