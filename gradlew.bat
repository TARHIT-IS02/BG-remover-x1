@echo off
setlocal
set APP_HOME=%~dp0
set WRAPPER_JAR=%APP_HOME%gradle\wrapper\gradle-wrapper.jar

if exist "%WRAPPER_JAR%" (
    java -jar "%WRAPPER_JAR%" %*
    exit /b %ERRORLEVEL%
)

where gradle >nul 2>nul
if %ERRORLEVEL%==0 (
    echo Notice: gradle-wrapper.jar not found; falling back to system gradle. 1>&2
    gradle %*
    exit /b %ERRORLEVEL%
)

echo Error: Neither gradle-wrapper.jar nor system gradle was found. 1>&2
exit /b 1
