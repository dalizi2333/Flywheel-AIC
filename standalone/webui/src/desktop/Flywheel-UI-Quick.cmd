@echo off
setlocal
set "JVM=java.exe"
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JVM=%JAVA_HOME%\bin\java.exe"
"%JVM%" -Xmx960m -XX:TieredStopAtLevel=1 -XX:CompileThresholdScaling=0.25 -Dpolyglot.engine.Mode=latency --enable-native-access=ALL-UNNAMED -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -cp "%~dp0lib\*" DesktopDemo %*
exit /b %ERRORLEVEL%
