@echo off
setlocal
pushd "%~dp0"
call build.cmd
if errorlevel 1 (popd & exit /b 1)
if exist "%SystemRoot%\System32\Npcap\wpcap.dll" set "PATH=%SystemRoot%\System32\Npcap;%PATH%"
javac --release 21 -encoding UTF-8 -cp "lib\*" -d build @build\sources.txt src\test\java\com\networkthreatanalyzer\capture\PcapTestFixtures.java src\test\java\com\networkthreatanalyzer\capture\PipelineSmoke.java
if errorlevel 1 (popd & exit /b 1)
java "-Djava.library.path=%CD%\cuda" -cp "build;lib\*" com.networkthreatanalyzer.capture.PipelineSmoke %*
set "ANALYZER_TEST_RESULT=%ERRORLEVEL%"
popd
exit /b %ANALYZER_TEST_RESULT%
