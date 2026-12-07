@echo off
setlocal
if not defined JAVA_HOME (
  echo Set JAVA_HOME to your 64-bit JDK installation folder.
  exit /b 1
)
where nvcc >nul 2>&1 || (echo NVIDIA nvcc is required. & exit /b 1)
where cl >nul 2>&1 || (echo Open an x64 Visual Studio Developer Command Prompt. & exit /b 1)
pushd "%~dp0"
nvcc --shared --cudart static -I"%JAVA_HOME%\include" -I"%JAVA_HOME%\include\win32" packet_cuda.cu -o packet_cuda.dll %*
set "CUDA_BUILD_RESULT=%ERRORLEVEL%"
popd
exit /b %CUDA_BUILD_RESULT%
