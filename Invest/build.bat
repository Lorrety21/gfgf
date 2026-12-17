@echo off
cd /d "%~dp0"
javac -encoding UTF-8 --release 17 -d classes src\Main.java src\Store.java src\LocalLogin.java && jar cfm Invest.jar manifest.txt -C classes . schema.sql
if errorlevel 1 pause
