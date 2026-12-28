@echo off
setlocal
pushd "%~dp0"
chcp 65001 >nul
if defined GRAALVM_HOME set "JAVA_HOME=%GRAALVM_HOME%"
call bin\stage.bat game.json --headless --console %*
set "rc=%errorlevel%"
popd
exit /b %rc%
