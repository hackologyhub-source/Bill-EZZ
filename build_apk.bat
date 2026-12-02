@echo off
REM Builds BillezzPro.apk from the command line on Windows. Needs JDK 17 (Android Studio's bundled JDK is fine) and the Android SDK.
setlocal
cd /d "%~dp0"
if not defined ANDROID_HOME if exist "%LOCALAPPDATA%\Android\Sdk" set ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk
if not defined ANDROID_HOME (echo Install Android Studio first, then run again: https://developer.android.com/studio & exit /b 1)
if not defined JAVA_HOME if exist "%ProgramFiles%\Android\Android Studio\jbr" set JAVA_HOME=%ProgramFiles%\Android\Android Studio\jbr
echo sdk.dir=%ANDROID_HOME:\=/%> local.properties
call gradlew.bat assembleDebug || exit /b 1
copy /y app\build\outputs\apk\debug\app-debug.apk BillezzPro.apk >nul
echo.
echo Done: BillezzPro.apk  (copy it to the phone and install it)
