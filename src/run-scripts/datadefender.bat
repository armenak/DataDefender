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

rem A project's own log4j2 configuration overrides the default in the jar.
set LOG_CONFIG=
for %%F in (log4j2.properties log4j2.xml log4j2.json) do (
    if not defined LOG_CONFIG if exist "%%F" set LOG_CONFIG="-Dlog4j2.configurationFile=%CD%\%%F"
)

java %LOG_CONFIG% -cp "extensions/*;extensions;lib/*;lib;%APP_HOME%\lib\*" com.strider.datadefender.DataDefender %*
