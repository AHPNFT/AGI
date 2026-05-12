@echo off
REM 版本管理脚本 (Windows)
REM 用法:
REM   bump_version.bat patch    - 修订号 +1 (bug fixes)
REM   bump_version.bat minor    - 次版本号 +1 (新功能)
REM   bump_version.bat major    - 主版本号 +1 (重大更新)
REM   bump_version.bat show     - 显示当前版本

setlocal enabledelayedexpansion

set PROPS_FILE=app\version.properties

if not exist "%PROPS_FILE%" (
    echo Error: %PROPS_FILE% not found
    exit /b 1
)

REM 读取当前版本
for /f "tokens=2 delims==" %%a in ('findstr "VERSION_MAJOR" %PROPS_FILE%') do set MAJOR=%%a
for /f "tokens=2 delims==" %%a in ('findstr "VERSION_MINOR" %PROPS_FILE%') do set MINOR=%%a
for /f "tokens=2 delims==" %%a in ('findstr "VERSION_PATCH" %PROPS_FILE%') do set PATCH=%%a
for /f "tokens=2 delims==" %%a in ('findstr "VERSION_CODE" %PROPS_FILE%') do set CODE=%%a

echo 当前版本: %MAJOR%.%MINOR%.%PATCH% (%CODE%)

if "%1"=="patch" (
    set /a NEW_PATCH=%PATCH% + 1
    set /a NEW_CODE=%CODE% + 1
    powershell -Command "(gc %PROPS_FILE%) -replace 'VERSION_PATCH=.*','VERSION_PATCH=%NEW_PATCH%' | Out-File -encoding ASCII %PROPS_FILE%"
    powershell -Command "(gc %PROPS_FILE%) -replace 'VERSION_CODE=.*','VERSION_CODE=%NEW_CODE%' | Out-File -encoding ASCII %PROPS_FILE%"
    echo 新版本: %MAJOR%.%MINOR%.%NEW_PATCH% (%NEW_CODE%)
) else if "%1"=="minor" (
    set /a NEW_MINOR=%MINOR% + 1
    set /a NEW_CODE=%CODE% + 1
    powershell -Command "(gc %PROPS_FILE%) -replace 'VERSION_MINOR=.*','VERSION_MINOR=%NEW_MINOR%' | Out-File -encoding ASCII %PROPS_FILE%"
    powershell -Command "(gc %PROPS_FILE%) -replace 'VERSION_PATCH=.*','VERSION_PATCH=0' | Out-File -encoding ASCII %PROPS_FILE%"
    powershell -Command "(gc %PROPS_FILE%) -replace 'VERSION_CODE=.*','VERSION_CODE=%NEW_CODE%' | Out-File -encoding ASCII %PROPS_FILE%"
    echo 新版本: %MAJOR%.%NEW_MINOR%.0 (%NEW_CODE%)
) else if "%1"=="major" (
    set /a NEW_MAJOR=%MAJOR% + 1
    set /a NEW_CODE=%CODE% + 1
    powershell -Command "(gc %PROPS_FILE%) -replace 'VERSION_MAJOR=.*','VERSION_MAJOR=%NEW_MAJOR%' | Out-File -encoding ASCII %PROPS_FILE%"
    powershell -Command "(gc %PROPS_FILE%) -replace 'VERSION_MINOR=.*','VERSION_MINOR=0' | Out-File -encoding ASCII %PROPS_FILE%"
    powershell -Command "(gc %PROPS_FILE%) -replace 'VERSION_PATCH=.*','VERSION_PATCH=0' | Out-File -encoding ASCII %PROPS_FILE%"
    powershell -Command "(gc %PROPS_FILE%) -replace 'VERSION_CODE=.*','VERSION_CODE=%NEW_CODE%' | Out-File -encoding ASCII %PROPS_FILE%"
    echo 新版本: %NEW_MAJOR%.0.0 (%NEW_CODE%)
) else if "%1"=="show" (
    REM 已显示
) else (
    echo 用法: %0 {patch^|minor^|major^|show}
    exit /b 1
)

endlocal
