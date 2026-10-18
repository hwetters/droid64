@echo off
rem Builds and runs the DroiD64 web services in a container, with podman or docker.
rem   droid64-web start     build the image if needed, and start the container
rem   droid64-web stop      stop the container, which is then removed
rem   droid64-web restart   stop and start, like after changing the port or heap
rem   droid64-web status    show whether it runs
rem   droid64-web logs      follow the log of Tomcat, until Ctrl+C
rem   droid64-web build     build the image again
rem   droid64-web remove    stop the container and remove the image
rem Settings, like: set DROID64_WEB_PORT=8081
rem   DROID64_ENGINE    podman or docker, podman by default when it is installed
rem   DROID64_WEB_PORT  the port on this computer, 8080 by default
rem   DROID64_WEB_HEAP  the largest Java heap, 1g by default. Large Amiga hard disks need more.

setlocal
set IMAGE=droid64-web:${project.version}
set NAME=droid64-web
set PORT=%DROID64_WEB_PORT%
if "%PORT%"=="" set PORT=8080
set HEAP=%DROID64_WEB_HEAP%
if "%HEAP%"=="" set HEAP=1g

set ENGINE=%DROID64_ENGINE%
if not "%ENGINE%"=="" goto engine_found
where podman >nul 2>&1 && set ENGINE=podman
if not "%ENGINE%"=="" goto engine_found
where docker >nul 2>&1 && set ENGINE=docker
if not "%ENGINE%"=="" goto engine_found
echo Neither podman nor docker was found. Install one of them, or set DROID64_ENGINE.
exit /b 1
:engine_found

if "%1"=="start" goto start
if "%1"=="stop" goto stop
if "%1"=="restart" goto restart
if "%1"=="status" goto status
if "%1"=="logs" goto logs
if "%1"=="build" goto build
if "%1"=="remove" goto remove
echo Usage: %~n0 start^|stop^|restart^|status^|logs^|build^|remove
exit /b 2

:build
%ENGINE% build -t %IMAGE% -f "%~dp0Containerfile" "%~dp0."
exit /b %errorlevel%

:start
call :running
if %errorlevel%==0 (
	echo %NAME% already runs. Stop it first, or use restart.
	exit /b 0
)
rem A new version gets an image of its own
%ENGINE% image inspect %IMAGE% >nul 2>&1
if errorlevel 1 (
	%ENGINE% build -t %IMAGE% -f "%~dp0Containerfile" "%~dp0."
	if errorlevel 1 exit /b 1
)
rem Removed when it stops, so the next start uses the settings of then
%ENGINE% run -d --rm --name %NAME% -p %PORT%:8080 -e CATALINA_OPTS=-Xmx%HEAP% %IMAGE% >nul
if errorlevel 1 exit /b 1
echo %NAME% started with %ENGINE%: http://localhost:%PORT%/droid64/
exit /b 0

:stop
call :running
if %errorlevel%==0 (
	%ENGINE% stop %NAME% >nul
	echo %NAME% stopped.
) else (
	echo %NAME% does not run.
)
exit /b 0

:restart
call :stop
goto start

:status
call :running
if %errorlevel%==0 (
	%ENGINE% ps --filter "name=^%NAME%$"
) else (
	echo %NAME% does not run.
)
exit /b 0

:logs
%ENGINE% logs -f %NAME%
exit /b %errorlevel%

:remove
call :stop
%ENGINE% rmi %IMAGE%
exit /b %errorlevel%

rem errorlevel 0 when the container runs
:running
set RUNNING=
for /f %%i in ('%ENGINE% ps -q --filter "name=^%NAME%$"') do set RUNNING=%%i
if "%RUNNING%"=="" exit /b 1
exit /b 0
