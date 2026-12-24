@echo off
rem Build first: mvn package (from the repo root)
java -Dfile.encoding=UTF-8 -jar target\login-server.jar
