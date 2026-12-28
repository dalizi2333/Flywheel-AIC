@echo off
chcp 65001 >nul
call "%~dp0Physics.cmd" "%~1" --console --debug
exit /b %errorlevel%
