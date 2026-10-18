@echo off
rem Starts DroiD64 with the jar and the lib folder next to this script.
rem The largest Java heap is Java's default, a quarter of the memory, unless DROID64_HEAP is set, like:
rem   set DROID64_HEAP=4g
rem Large disk images, like Amiga hard disks, need a larger heap. To always use one, remove rem from the next line:
rem set DROID64_HEAP=4g

setlocal
set HEAP=
if not "%DROID64_HEAP%"=="" set HEAP=-Xmx%DROID64_HEAP%
java %HEAP% -jar "%~dp0droid64-${project.version}.jar" %*
