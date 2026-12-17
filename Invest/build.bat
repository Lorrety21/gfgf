@echo off
cd /d "%~dp0"
javac -encoding UTF-8 --release 17 -d classes src\Main.java src\Store.java && jar cfm Invest.jar manifest.txt -C classes .
if errorlevel 1 pause
