@echo off
setlocal
if not exist "%~dp0model\ysm.json" (
    echo Place the unpacked sample in the model directory beside this launcher.
    exit /b 1
)
call "%~dp0bin\preview.bat" "%~dp0model" %*
exit /b %errorlevel%
