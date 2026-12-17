@echo off
setlocal EnableDelayedExpansion
set "WRAPPER_DIR=%~dp0.mvn\wrapper"
set "MAVEN_VERSION=3.9.9"
set "MAVEN_HOME=%WRAPPER_DIR%\apache-maven-%MAVEN_VERSION%"
if not exist "%MAVEN_HOME%\bin\mvn.cmd" (
  if not exist "%WRAPPER_DIR%" mkdir "%WRAPPER_DIR%"
  set "ARCHIVE=%WRAPPER_DIR%\apache-maven-%MAVEN_VERSION%-bin.zip"
  if not exist "!ARCHIVE!" powershell -NoProfile -ExecutionPolicy Bypass -Command "Invoke-WebRequest -UseBasicParsing 'https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/%MAVEN_VERSION%/apache-maven-%MAVEN_VERSION%-bin.zip' -OutFile '!ARCHIVE!'"
  powershell -NoProfile -ExecutionPolicy Bypass -Command "Expand-Archive -Force '!ARCHIVE!' '!WRAPPER_DIR!'"
)
call "%MAVEN_HOME%\bin\mvn.cmd" %*
endlocal
