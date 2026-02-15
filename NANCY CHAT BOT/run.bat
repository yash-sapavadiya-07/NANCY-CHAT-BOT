@echo off
title Velvet Chat Server
echo Starting Velvet Chat Server...
javac WebChatServer.java
if %errorlevel% neq 0 (
    echo Compilation failed!
    pause
    exit /b %errorlevel%
)
start http://localhost:8081
java WebChatServer
pause
