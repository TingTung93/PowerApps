@echo off
REM Medical Supply Tracking launcher.
REM   run-medical-supply.cmd              Browser UI (default)
REM   run-medical-supply.cmd --classic-ui Swing desktop fallback
setlocal EnableDelayedExpansion
set "JAR=%~dp0MedicalSupply-RC.jar"
if not exist "%JAR%" set "JAR=%~dp0dist\MedicalSupply-RC.jar"
if not exist "%JAR%" (
  echo MedicalSupply-RC.jar was not found. Run build.ps1 first.
  pause
  exit /b 1
)
if exist "%JAR%.sha256" (
  set "EXPECTED="
  set "ACTUAL="
  for /f "tokens=1" %%H in (%JAR%.sha256) do set "EXPECTED=%%H"
  for /f "skip=1 tokens=1" %%H in ('certutil -hashfile "%JAR%" SHA256') do if not defined ACTUAL set "ACTUAL=%%H"
  if /I not "!EXPECTED!"=="!ACTUAL!" (
    echo Package verification failed. Do not run this JAR; contact support.
    pause
    exit /b 2
  )
)
java -jar "%JAR%" %*
if errorlevel 1 pause
endlocal
