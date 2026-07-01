@echo off
echo [1/2] Creation du Fat JAR avec Maven...
call mvn clean package -DskipTests

if %ERRORLEVEL% NEQ 0 (
    echo Erreur lors de la compilation Maven.
    pause
    exit /b %ERRORLEVEL%
)

echo [2/2] Conversion du JAR en EXE avec jpackage...
REM On cree un dossier temporaire pour isoler le JAR
if not exist "dist" mkdir "dist"
copy "target\Point-Courbe-altitude-1.0-SNAPSHOT.jar" "dist\"

jpackage ^
  --input dist ^
  --name "Point-Courbe-Altitude" ^
  --main-jar Point-Courbe-altitude-1.0-SNAPSHOT.jar ^
  --main-class org.elge.spaceup.Main ^
  --type exe ^
  --win-dir-chooser ^
  --win-shortcut ^
  --dest output_exe

echo Termine ! L'exécutable se trouve dans le dossier 'output_exe'.
pause
