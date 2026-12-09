@echo off
setlocal enabledelayedexpansion

set APP_NAME=Point-Courbe-Altitude
set APP_VERSION=1.0.0
set JAR_NAME=Point-Courbe-altitude-%APP_VERSION%.jar

echo [1/3] Compilation, tests et creation du Fat JAR avec Maven...
call mvn clean package
if %ERRORLEVEL% NEQ 0 (
    echo Erreur lors de la compilation ou des tests Maven.
    exit /b %ERRORLEVEL%
)

if not exist "target\%JAR_NAME%" (
    echo Fat JAR introuvable : target\%JAR_NAME%
    exit /b 1
)

echo [2/3] Preparation des dossiers dist et output_exe...
if exist "dist" rmdir /s /q "dist"
mkdir "dist"
copy /Y "target\%JAR_NAME%" "dist\" >nul

if exist "output_exe" rmdir /s /q "output_exe"

echo [3/3] Packaging Windows avec jpackage...
set HAS_WIX=0
where wix >nul 2>nul && set HAS_WIX=1
where candle >nul 2>nul && set HAS_WIX=1

if "%HAS_WIX%"=="1" (
    echo WiX detecte : generation de l'installateur Windows ^(.exe^)...
    jpackage ^
      --input dist ^
      --name "%APP_NAME%" ^
      --app-version "%APP_VERSION%" ^
      --vendor "ELGE SpaceUP" ^
      --description "Topographic Contour Generator" ^
      --main-jar "%JAR_NAME%" ^
      --main-class org.elge.spaceup.Main ^
      --type exe ^
      --win-dir-chooser ^
      --win-shortcut ^
      --win-menu ^
      --dest output_exe
) else (
    echo [INFO] WiX Toolset non detecte : generation d'une image portable ^(--type app-image^)...
    echo        ^(Pour un installateur .exe unique, installez WiX Toolset v3/v4+ puis relancez.^)
    jpackage ^
      --input dist ^
      --name "%APP_NAME%" ^
      --app-version "%APP_VERSION%" ^
      --vendor "ELGE SpaceUP" ^
      --description "Topographic Contour Generator" ^
      --main-jar "%JAR_NAME%" ^
      --main-class org.elge.spaceup.Main ^
      --type app-image ^
      --dest output_exe
)

if %ERRORLEVEL% NEQ 0 (
    echo Erreur lors du packaging jpackage.
    exit /b %ERRORLEVEL%
)

echo Termine ! Le package se trouve dans le dossier 'output_exe'.
endlocal
