@echo off
REM ============================================================
REM 启动开发环境（不修改系统 JAVA_HOME，避免影响本机 Java 8 项目）
REM 用法：双击，或在项目根目录执行 run.cmd
REM ============================================================
setlocal

set "JAVA_HOME=D:\Tools\Java\jdk-17.0.21.1+2"
set "MAVEN_HOME=D:\Tools\apache-maven-3.9.9"
set "PATH=%JAVA_HOME%\bin;%MAVEN_HOME%\bin;%PATH%"

echo [env] JAVA_HOME=%JAVA_HOME%
java -version
echo.
echo [env] 启动 lesson-ai ...
call mvn spring-boot:run

endlocal
