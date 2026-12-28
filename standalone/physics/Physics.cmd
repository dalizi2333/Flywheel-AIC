@echo off
setlocal
pushd "%~dp0"
if defined GRAALVM_HOME set "JAVA_HOME=%GRAALVM_HOME%"
set "VM=java.exe"
if defined JAVA_HOME set "VM=%JAVA_HOME%\bin\java.exe"
set "ROOT=%FLYWHEEL_MODEL_ROOT%"
if not defined ROOT set "ROOT=%USERPROFILE%\Documents\Flywheel-AIC-Stage\Flywheel-gpu-item-vertices\standalone\examples\field\minecraft\snapshot"
if not "%~1"=="" set "ROOT=%~f1"
if not exist "%ROOT%\lumine\ysm.json" goto missing
if not exist "%ROOT%\paimon\ysm.json" goto missing
set "CEF="
if exist windows_amd64.tar.gz set "CEF=-Daic.offline=true -Daic.archive=windows_amd64.tar.gz"
"%VM%" --enable-native-access=ALL-UNNAMED -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -Daic.cache=runtime-cache %CEF% "-Daic.modelRoot=%ROOT%" %STAGE_OPTS% -cp "lib\*" dev.engine_room.flywheel.stage.Stage game.json %2 %3
set "rc=%errorlevel%"
popd
exit /b %rc%
:missing
echo Expected a local snapshot folder with lumine and paimon. Drag that folder onto Physics.cmd.
echo "%ROOT%"
popd
pause
exit /b 1
