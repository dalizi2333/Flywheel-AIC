@echo off
setlocal
if "%~1"=="" (
    echo Drag game.json, a story script or a scene onto this launcher.
    echo Usage: stage-flywheel.cmd game.json [frame.png]
    exit /b 2
)
set "STAGE_OPTS=%STAGE_OPTS% -Daic.ui=flywheel"
"%~dp0stage.bat" %*
