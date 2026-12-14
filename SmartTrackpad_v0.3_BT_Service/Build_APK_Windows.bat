@echo off
cd /d "%~dp0"
if not defined JAVA_HOME if exist "%ProgramFiles%\Android\Android Studio\jbr\bin\java.exe" set "JAVA_HOME=%ProgramFiles%\Android\Android Studio\jbr"
if not defined ANDROID_HOME if exist "%LOCALAPPDATA%\Android\Sdk" set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
call gradlew.bat :app:assembleDebug --stacktrace
if errorlevel 1 (
 echo Build failed. Review the error above. Android SDK 35 and JDK 17 are required.
) else (
 echo APK: app\build\outputs\apk\debug\app-debug.apk
 explorer "%~dp0app\build\outputs\apk\debug"
)
pause
