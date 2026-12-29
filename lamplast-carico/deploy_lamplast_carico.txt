@echo off
rem Copia la build di lamplast-carico nel Tomcat Lamplast (server dedicato alle applicazioni Lamplast).
rem Il Deploy del Toolset CaptainCasa non porta le classi e i jar costruiti da Maven: si usa questo.
rem Il file sta nella radice del progetto: i percorsi sono relativi alla sua cartella.
setlocal
set SRC=%~dp0target\lamplast-carico
rem Tomcat del Toolset Lamplast; altro percorso: set LAMPLAST_TOMCAT=... prima di lanciare lo script
if not defined LAMPLAST_TOMCAT set LAMPLAST_TOMCAT=C:\CC_20260331_lamplast\server\tomcat
set DST=%LAMPLAST_TOMCAT%\webapps\lamplast-carico

if not exist "%LAMPLAST_TOMCAT%\webapps" (
  echo Tomcat Lamplast non trovato: %LAMPLAST_TOMCAT%
  echo.
echo Avviare il Tomcat Lamplast, poi http://localhost:50000/lamplast-carico/
pause
  exit /b 1
)

rem Tomcat deve essere fermo: su Windows un Tomcat acceso tiene bloccati i jar e la copia riesce a meta'.
rem In sviluppo tutti i Tomcat usano la porta 50000: se risponde, uno dei due e' acceso.
netstat -ano | findstr /r /c:":50000 .*LISTENING" >nul
if not errorlevel 1 (
  echo La porta 50000 e' in uso: fermare Tomcat ^(Lamplast o eOneSuite^) prima del deploy.
  echo.
echo Avviare il Tomcat Lamplast, poi http://localhost:50000/lamplast-carico/
pause
  exit /b 1
)

if not exist "%SRC%\WEB-INF\classes" (
  echo Build non trovata in %SRC%: fare prima Maven clean install di lamplast-carico.
  echo.
echo Avviare il Tomcat Lamplast, poi http://localhost:50000/lamplast-carico/
pause
  exit /b 1
)
echo Copio la build in Tomcat: %DST%

rem toglie la vecchia applicazione (cartella, o file rimasto per errore) e la sua cache di Tomcat
if exist "%DST%\" rmdir /s /q "%DST%"
if exist "%DST%" del /f /q "%DST%"
if exist "%LAMPLAST_TOMCAT%\work\Catalina\localhost\lamplast-carico\" rmdir /s /q "%LAMPLAST_TOMCAT%\work\Catalina\localhost\lamplast-carico"

xcopy /E /I /Y /Q "%SRC%" "%DST%\"
echo.
echo Controllo (devono comparire AvvioLamplast.class e carico-ui-*.jar):
dir /b "%DST%\WEB-INF\classes\it\eone\lamplast\carico"
dir /b "%DST%\WEB-INF\lib\carico-ui-*.jar"
echo.
echo Avviare il Tomcat Lamplast, poi http://localhost:50000/lamplast-carico/
pause
