@echo off
mvn clean package
if errorlevel 1 exit /b 1
java -jar target\fk-binds-1.0.0.jar
