@echo off
rem OffArk: preparar Mi kit desde el PC, desde el repositorio (para desarrollo).
rem Lo normal para cualquier persona es el zip con Java incluido (builder\README.md).
rem Necesita JDK 17+, el SDK de Android y Node (compila el programa con Gradle la primera vez).
setlocal
chcp 65001 >nul
set "HERE=%~dp0"
set "JAR=%HERE%..\app\composeApp\build\kitpc\offark-kit-pc.jar"
pushd "%HERE%..\app"
call gradlew.bat -q :composeApp:kitPcJar
set "BUILD=%ERRORLEVEL%"
popd
if not "%BUILD%"=="0" if not exist "%JAR%" (
  echo No se pudo compilar el programa. Mira builder\README.md.
  if "%~1"=="" pause
  exit /b 1
)
java -Xmx2g -Doffark.console.utf8=true "-Doffark.home=%HERE%." -jar "%JAR%" %*
set "CODE=%ERRORLEVEL%"
if "%~1"=="" (
  echo.
  pause
)
exit /b %CODE%
