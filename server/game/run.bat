@echo off
rem Build first: mvn package (from the repo root)
java -Xmx2g -Dfile.encoding=UTF-8 -jar target\game-server.jar
