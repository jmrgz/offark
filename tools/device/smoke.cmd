@echo off
rem OffArk: prueba rapida en el movil por USB (adb). Lanza smoke.sh con Git Bash.
rem   smoke.cmd               instala el APK debug y recorre las pantallas
rem   smoke.cmd --dry-run     solo el plan, sin movil
rem   smoke.cmd --no-install  usa la app ya instalada
rem Capturas y registros en ..\pruebas\capturas\<fecha-hora>\ (carpeta junto al repo)
setlocal
set "BASH="
if exist "%ProgramFiles%\Git\bin\bash.exe" set "BASH=%ProgramFiles%\Git\bin\bash.exe"
if not defined BASH if exist "%LocalAppData%\Programs\Git\bin\bash.exe" set "BASH=%LocalAppData%\Programs\Git\bin\bash.exe"
if not defined BASH for /f "delims=" %%B in ('where bash.exe 2^>nul') do if not defined BASH set "BASH=%%B"
if not defined BASH (
  echo No encuentro Git Bash ^(bash.exe^). Instala Git para Windows o lanza tools/device/smoke.sh desde Git Bash.
  exit /b 1
)
"%BASH%" "%~dp0smoke.sh" %*
exit /b %ERRORLEVEL%
