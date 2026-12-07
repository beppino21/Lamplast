@echo off
rem Copia la build di lamplast-carico nel Tomcat di sviluppo (come deploy_ewfserver.bat di eWF).
rem Il Deploy del Toolset CaptainCasa non porta le classi e i jar costruiti da Maven: si usa questo.
rem Il file sta nella radice del progetto: i percorsi sono relativi alla sua cartella.
setlocal
set SRC=%~dp0target\lamplast-carico
set DST=C:\CC_20261019_eOneSuite\server\tomcat\webapps\lamplast-carico

if not exist "%SRC%\WEB-INF\classes" (
  echo Build non trovata in %SRC%: fare prima Maven clean install di lamplast-carico.
  pause
  exit /b 1
)
echo Copio la build in Tomcat: %DST%

rem toglie la vecchia applicazione (cartella, o file rimasto per errore)
if exist "%DST%\" rmdir /s /q "%DST%"
if exist "%DST%" del /f /q "%DST%"

xcopy /E /I /Y /Q "%SRC%" "%DST%\"
echo.
echo Controllo (devono comparire AvvioLamplast.class e carico-ui-*.jar):
dir /b "%DST%\WEB-INF\classes\it\eone\lamplast\carico"
dir /b "%DST%\WEB-INF\lib\carico-ui-*.jar"
pause
