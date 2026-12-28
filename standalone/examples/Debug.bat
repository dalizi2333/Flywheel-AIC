@echo off
setlocal
pushd "%~dp0"
chcp 65001 >nul
if defined GRAALVM_HOME set "JAVA_HOME=%GRAALVM_HOME%"
set "STAGE_OPTS=-Daic.cache=runtime-cache %STAGE_OPTS%"
if exist windows_amd64.tar.gz set "STAGE_OPTS=%STAGE_OPTS% -Daic.archive=windows_amd64.tar.gz -Daic.offline=true"
call bin\stage.bat game.json --console --debug %*
set "rc=%errorlevel%"
popd
exit /b %rc%
