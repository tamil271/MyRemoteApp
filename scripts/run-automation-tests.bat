@echo off
setlocal enabledelayedexpansion

set "PROJECT_ROOT=%~dp0.."
pushd "%PROJECT_ROOT%"

set "BUILD_STATUS=FAIL"
set "UNIT_STATUS=FAIL"
set "INSTR_STATUS=BLOCKED"
set "DEVICE_MODEL=None"
set "ANDROID_VER=N/A"
set "EXIT_CODE=0"

if not exist "reports\automation" mkdir "reports\automation"

echo [1/6] Validating Java...
java -version >nul 2>&1
if errorlevel 1 (
    echo ERROR: Java JDK not found in PATH.
    set "EXIT_CODE=1"
    goto :report
)

echo [2/6] Validating Gradle Wrapper...
if not exist "gradlew.bat" (
    echo ERROR: gradlew.bat not found.
    set "EXIT_CODE=1"
    goto :report
)

echo [3/6] Checking Android SDK and ADB...
adb version >nul 2>&1
if errorlevel 1 (
    echo WARNING: adb not found in PATH. Instrumentation tests will be BLOCKED.
    set "ADB_OK=0"
) else (
    set "ADB_OK=1"
)

set "DEVICE_ID="
if "%ADB_OK%"=="1" (
    for /f "skip=1 tokens=1,2" %%a in ('adb devices') do (
        if "%%b"=="device" if not defined DEVICE_ID set "DEVICE_ID=%%a"
    )
)

if defined DEVICE_ID (
    for /f "usebackq delims=" %%m in (`adb -s !DEVICE_ID! shell getprop ro.product.model`) do set "DEVICE_MODEL=%%m"
    for /f "usebackq delims=" %%v in (`adb -s !DEVICE_ID! shell getprop ro.build.version.release`) do set "ANDROID_VER=%%v"
    echo Detected device: !DEVICE_ID! ^(!DEVICE_MODEL!, Android !ANDROID_VER!^)
    adb -s !DEVICE_ID! logcat -c >nul 2>&1
) else (
    echo No authorized Android device/emulator detected. Instrumentation will be marked BLOCKED.
)

echo [4/6] Building debug APK...
call gradlew.bat assembleDebug
if errorlevel 1 (
    set "BUILD_STATUS=FAIL"
    set "EXIT_CODE=1"
    goto :report
)
set "BUILD_STATUS=PASS"

echo [5/6] Running unit tests (testDebugUnitTest)...
call gradlew.bat testDebugUnitTest
if errorlevel 1 (
    set "UNIT_STATUS=FAIL"
    set "EXIT_CODE=1"
) else (
    set "UNIT_STATUS=PASS"
)

echo [6/6] Running instrumentation/UI tests (connectedDebugAndroidTest)...
if defined DEVICE_ID (
    call gradlew.bat :app:connectedDebugAndroidTest
    if errorlevel 1 (
        set "INSTR_STATUS=FAIL"
        set "EXIT_CODE=1"
    ) else (
        set "INSTR_STATUS=PASS"
    )
    adb -s %DEVICE_ID% logcat -d > "reports\automation\automation-log.txt"
) else (
    set "INSTR_STATUS=BLOCKED"
)

:report
powershell -NoProfile -ExecutionPolicy Bypass -File "scripts\generate-report.ps1" ^
    -ProjectRoot "%CD%" ^
    -BuildStatus "%BUILD_STATUS%" ^
    -UnitStatus "%UNIT_STATUS%" ^
    -InstrStatus "%INSTR_STATUS%" ^
    -DeviceModel "%DEVICE_MODEL%" ^
    -AndroidVersion "%ANDROID_VER%"

echo.
echo ============================================
echo BUILD: %BUILD_STATUS% ^| UNIT: %UNIT_STATUS% ^| INSTR: %INSTR_STATUS%
echo Report: reports\automation\index.html
echo ============================================

popd
exit /b %EXIT_CODE%
