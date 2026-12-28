@echo off
cd /d "%~dp0"
if not exist out mkdir out
if "%1"=="share" set SHARE=1
javac --release 17 -encoding UTF-8 -d out src\main\java\com\example\app\*.java || goto end
java -cp "out;lib\sqlite-jdbc-3.41.2.2.jar" com.example.app.Main
:end
pause
