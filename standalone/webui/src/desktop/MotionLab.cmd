@echo off
call "%~dp0Flywheel-UI.cmd" --responsive "%~dp0MotionLab.html"
exit /b %ERRORLEVEL%
