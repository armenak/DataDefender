@echo off
rem Runs DataDefender from its install directory (the parent of this script's
rem directory), adding extensions\ and lib\ from the current directory.  Set
rem DATADEFENDER_HOME if this script is copied out of the install.

setlocal
if defined DATADEFENDER_HOME (
    set "APP_HOME=%DATADEFENDER_HOME%"
) else (
    set "APP_HOME=%~dp0.."
)

if not exist "%APP_HOME%\lib\DataDefender.jar" (
    echo DataDefender.jar not found in %APP_HOME%\lib, set DATADEFENDER_HOME to the install directory 1>&2
    exit /b 1
)

java -cp "extensions/*;extensions;lib/*;lib;%APP_HOME%\lib\*" com.strider.datadefender.DataDefender %*
