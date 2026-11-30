@echo off
rem =====================================================================
rem  校园智能客服（CampusAIHelp）一键启动
rem  顺序拉起：Redis(6379) -> Spring Boot 后端(8080) -> Vue 前端(5173)
rem
rem  · 重复双击是安全的：端口已经在监听 = 服务已经在跑，直接跳过，不会起两份
rem  · 每个服务一个独立窗口，窗口标题写着服务名，日志出错当场能看到
rem  · 想停某个服务，关掉它那个窗口就行；本启动器窗口和服务无关，可随手关
rem  · 本文件放在「代码」目录下（和 CampusAIHelp、campus-ai-web 同级），
rem    整个「代码」文件夹搬走了也能用：项目路径是按本文件位置算的
rem
rem  注意：本文件用 GBK（代码页 936）保存，中文提示才不会被 cmd 显示成乱码
rem =====================================================================
setlocal EnableExtensions DisableDelayedExpansion
chcp 936 >nul

rem ---------------- 依赖路径：mvn / npm / redis-server 都不在系统 PATH 里 ----------------
set "REDIS_DIR=D:\software\Redis-8.6.3-Windows-x64-msys2-with-Service\Redis-8.6.3-Windows-x64-msys2-with-Service"
set "MVN=D:\develop\apache-maven-3.9.11-bin\apache-maven-3.9.11\bin\mvn.cmd"
set "NODE_DIR=D:\develop\NodeJS"
rem 后端必须用 JDK 17。本机默认 JAVA_HOME 指向 JDK25，Lombok 1.18.32 在它下面注解处理会失效，
rem 编译时会刷一大片「找不到符号 getXxx / log」，看着像代码写坏了，其实是 JDK 版本问题。
set "JDK17=D:\develop\jdk"

rem %~dp0 = 本文件所在目录（末尾自带一个反斜杠）
set "BACKEND_DIR=%~dp0CampusAIHelp"
set "FRONTEND_DIR=%~dp0campus-ai-web"

rem ---------------- 自己调自己：带参数说明这个窗口是来跑某个服务的子进程 ----------------
if /i "%~1"=="redis"    goto :run_redis
if /i "%~1"=="backend"  goto :run_backend
if /i "%~1"=="frontend" goto :run_frontend

title CampusAIHelp 一键启动
echo =====================================================================
echo  CampusAIHelp 一键启动：Redis + 后端 + 前端
echo =====================================================================
echo.

rem ---------------- 先做存在性检查：缺哪个当场说清楚，别跑到一半才报错 ----------------
set "MISSING="
call :check_path "%REDIS_DIR%"                  Redis 目录
call :check_path "%MVN%"                        Maven
call :check_path "%JDK17%\bin\java.exe"         JDK 17
call :check_path "%BACKEND_DIR%"                后端项目
call :check_path "%FRONTEND_DIR%"               前端项目
if defined MISSING (
  echo.
  echo 上面标了「缺失」的路径找不到，请改本文件开头那几行 set 改成你机器上的真实路径。
  pause
  exit /b 1
)
echo.

rem ================= Redis =================
call :is_port_busy 6379
if errorlevel 1 (
  echo   Redis     6379 未启动，正在拉起...
  start "CampusAIHelp-Redis[6379]" cmd /c "%~f0" redis
  call :wait_port 6379 Redis 30
  if errorlevel 1 echo   Redis     30 秒内没监听上，去看 CampusAIHelp-Redis 窗口的报错
) else (
  echo   Redis     6379 已在监听，跳过
)

rem ================= 后端 =================
call :is_port_busy 8080
if errorlevel 1 (
  echo   后端      8080 未启动，正在编译并拉起（首次约 1 分钟）...
  start "CampusAIHelp-Backend[8080]" cmd /c "%~f0" backend
  call :wait_port 8080 后端 240
  if errorlevel 1 echo   后端      240 秒内没起来，去看 CampusAIHelp-Backend 窗口的报错
) else (
  echo   后端      8080 已在监听，跳过
)

rem ================= 前端 =================
call :is_port_busy 5173
if errorlevel 1 (
  echo   前端      5173 未启动，正在拉起...
  start "CampusAIHelp-Web[5173]" cmd /c "%~f0" frontend
  call :wait_port 5173 前端 90
  if errorlevel 1 echo   前端      90 秒内没起来，去看 CampusAIHelp-Web 窗口的报错
) else (
  echo   前端      5173 已在监听，跳过
)

echo.
call :is_port_busy 5173
if errorlevel 1 (
  echo 前端窗口里有报错的话先修它；修好后端口检查会自动跳过已启动的服务，直接再双击本文件即可。
) else (
  echo 三个服务都好了，正在打开浏览器...
  start "" "http://localhost:5173"
)

echo.
echo =====================================================================
echo  前端    http://localhost:5173   ← 浏览器访问这个
echo  后端    http://localhost:8080
echo  Redis   localhost:6379（密码在 redis.conf 的 requirepass 里）
echo  数据库  PostgreSQL 走 Windows 服务 postgresql-x64-17，一般是自启的；
echo          后端要是报连不上库，services.msc 里把它启动起来再双击本文件。
echo =====================================================================
echo 按任意键关闭本启动器（不影响已经起来的三个服务）
pause >nul
exit /b 0

rem =====================================================================
rem  下面是子进程入口：每个服务在自己的窗口里跑，日志留在窗口里
rem =====================================================================

:run_redis
title CampusAIHelp-Redis[6379]
cd /d "%REDIS_DIR%"
rem 必须用 redis.conf 启动而不是裸启动：conf 里开了 requirepass，后端 application.yml 依赖这个密码；
rem conf 里的 dir 是相对路径，所以工作目录也得是 Redis 目录，否则 dump.rdb 会写到别处。
rem 注意只能用相对名：这是 msys2 版 redis-server，喂给它绝对路径 D:\...\redis.conf 会被拼成
rem "/Redis-8.6.3.../D:\software\...\redis.conf" 然后报 can't open config file。
rem 先 cd 进来再敲相对名（和 Redis 目录自带的 start.bat 一个写法），实测可用。
echo 正在启动 Redis（密码读的是同目录 redis.conf）...
redis-server.exe redis.conf
echo.
echo Redis 进程退出了。上面是日志，窗口留着，关掉本窗口即可停止 Redis。
pause
exit /b

:run_backend
title CampusAIHelp-Backend[8080]
cd /d "%BACKEND_DIR%"
set "JAVA_HOME=%JDK17%"
set "PATH=%JDK17%\bin;%PATH%"
echo [1/2] 先把 common / user / admin 模块 install 一遍（改过代码后增量只要几秒）
echo       这一步不能省：start-module 依赖的 admin-module 是从本地仓库拿 jar 的，
echo       不 install 就会跑成旧包，新加的类在运行时根本不存在。
call "%MVN%" -o -q -DskipTests install
if errorlevel 1 goto :run_backend_failed
echo [2/2] 启动后端 start-module（8080；带 devtools，改完代码重启会快一些）
echo       想让它联网下载新依赖的话，把下面这条命令里的 -o 去掉。
call "%MVN%" -o -pl start-module spring-boot:run
:run_backend_failed
echo.
echo 后端进程退出了（编译失败或被关闭）。上面是日志，关掉本窗口即可停止后端。
pause
exit /b

:run_frontend
title CampusAIHelp-Web[5173]
cd /d "%FRONTEND_DIR%"
set "PATH=%NODE_DIR%;%PATH%"
if not exist "node_modules\" (
  echo 第一次跑：node_modules 不存在，先装依赖（要几分钟，装完这次就有了）
  call npm install
)
echo 启动 Vite 开发服务器（5173；/api 已经代理到 http://localhost:8080）
call npm run dev
echo.
echo 前端进程退出了。上面是日志，关掉本窗口即可停止前端。
pause
exit /b

rem =====================================================================
rem  工具子程序
rem =====================================================================

:check_path
rem %~1 = 路径，%~2 = 这个名字给人看
if exist "%~1" (
  echo   [OK]   %~2  %~1
) else (
  echo   [缺失] %~2  %~1
  set "MISSING=1"
)
exit /b

:is_port_busy
rem %~1 = 端口。有进程在监听这个端口时 ERRORLEVEL=0，否则为 1
rem 两段 findstr：先卡 ":端口 "，再卡 LISTENING，避免把连到该端口的客户端连接算成服务在跑
netstat -ano | findstr /c:":%~1 " | findstr /c:"LISTENING" >nul
exit /b

:wait_port
rem %~1 = 端口，%~2 = 名称，%~3 = 最多等多少秒
set "_LEFT=%~3"
:wait_port_loop
call :is_port_busy %~1
if not errorlevel 1 (
  echo   %~2      已就绪
  exit /b 0
)
set /a _LEFT-=1
if %_LEFT% leq 0 exit /b 1
rem cmd 没有 sleep，用 ping 两次本机地址顶一秒
ping -n 2 127.0.0.1 >nul 2>&1
goto :wait_port_loop
