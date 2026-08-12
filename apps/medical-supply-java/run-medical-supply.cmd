@echo off
REM Medical Supply Tracking launcher.
REM   run-medical-supply.cmd              Browser UI (default)
REM   run-medical-supply.cmd --classic-ui Swing desktop fallback
REM   run-medical-supply.cmd --self-test  Verify the selected development build
setlocal EnableDelayedExpansion
pushd "%~dp0" >nul
set "JAR=%~dp0MedicalSupply-RC.jar"
if not exist "%JAR%" if exist "%~dp0build.ps1" (
  echo Building the current Medical Supply development server...
  where pwsh.exe >nul 2>nul
  if not errorlevel 1 (
    pwsh.exe -NoProfile -File "%~dp0build.ps1" -OutputDirectory dist-dev
  ) else (
    powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0build.ps1" -OutputDirectory dist-dev
  )
  if errorlevel 1 (
    echo.
    echo Medical Supply development build failed.
    popd
    pause
    exit /b 1
  )
  set "JAR=%~dp0dist-dev\MedicalSupply-RC.jar"
)
if not exist "%JAR%" set "JAR=%~dp0dist\MedicalSupply-RC.jar"
if not exist "%JAR%" set "JAR=%~dp0dist-dev\MedicalSupply-RC.jar"
if not exist "%JAR%" set "JAR=%~dp0dist-release\MedicalSupply-RC.jar"
if not exist "%JAR%" (
  echo MedicalSupply-RC.jar was not found. Run build.ps1 first.
  popd
  pause
  exit /b 1
)
if exist "%JAR%.sha256" (
  set "EXPECTED="
  set "ACTUAL="
  for /f "usebackq tokens=1" %%H in ("%JAR%.sha256") do set "EXPECTED=%%H"
  for /f "skip=1 tokens=1" %%H in ('certutil -hashfile "%JAR%" SHA256') do if not defined ACTUAL set "ACTUAL=%%H"
  if /I not "!EXPECTED!"=="!ACTUAL!" (
    echo Package verification failed. Do not run this JAR; contact support.
    popd
    pause
    exit /b 2
  )
)
java -jar "%JAR%" %*
set "APP_EXIT=!ERRORLEVEL!"
popd
if not "!APP_EXIT!"=="0" pause
exit /b !APP_EXIT!
endlocal
