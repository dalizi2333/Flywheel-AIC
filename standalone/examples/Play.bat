@echo off
setlocal
pushd "%~dp0"
set "VM=javaw.exe"
if defined JAVA_HOME set "VM=%JAVA_HOME%\bin\javaw.exe"
if defined GRAALVM_HOME set "VM=%GRAALVM_HOME%\bin\javaw.exe"
set "RUNTIME=-Daic.cache=runtime-cache"
if exist windows_amd64.tar.gz set "RUNTIME=%RUNTIME% -Daic.archive=windows_amd64.tar.gz -Daic.offline=true"
"%VM%" --enable-native-access=ALL-UNNAMED %RUNTIME% %STAGE_OPTS% -cp "lib\*" dev.engine_room.flywheel.stage.Stage game.json %*
set "rc=%errorlevel%"
popd
exit /b %rc%
