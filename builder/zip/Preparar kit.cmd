@echo off
rem OffArk: preparar Mi kit (pendrive) desde el PC. Doble clic y responde a las preguntas.
rem Con opciones (ver --ayuda) se puede usar desde una consola: "Preparar kit.cmd" E:\ --actualizar
setlocal
chcp 65001 >nul
set "HERE=%~dp0"
"%HERE%runtime\bin\java.exe" -Xmx2g -Doffark.console.utf8=true "-Doffark.home=%HERE%." -jar "%HERE%lib\offark-kit-pc.jar" %*
set "CODE=%ERRORLEVEL%"
if "%~1"=="" (
  echo.
  pause
)
exit /b %CODE%
