@echo off
cd /d "%~dp0"
java -jar Invest.jar
if errorlevel 1 pause
