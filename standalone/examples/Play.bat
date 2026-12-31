@echo off
setlocal
pushd "%~dp0"
set "VM=javaw.exe"
if defined JAVA_HOME set "VM=%JAVA_HOME%\bin\javaw.exe"
if defined GRAALVM_HOME set "VM=%GRAALVM_HOME%\bin\javaw.exe"
"%VM%" --enable-native-access=ALL-UNNAMED %STAGE_OPTS% -cp "lib\*" dev.engine_room.flywheel.stage.Stage game.json %*
set "rc=%errorlevel%"
popd
exit /b %rc%
