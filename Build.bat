@echo off
rem Builds the signed release APK on this PC and copies it to apk\. Releases normally come from GitHub (push to main).
rem Caches live on D: (see ..\README.md "Keep C: free").
set "GRADLE_USER_HOME=D:\TestPY\App\_cache\gradle"
set "ANDROID_USER_HOME=D:\TestPY\App\_cache\android"
set "JAVA_HOME=D:\DevTools\jdk17"
set "ANDROID_HOME=D:\DevTools\android-sdk"
cd /d "D:\TestPY\App\GlassKeyboard"
call "D:\TestPY\App\GlassKeyboard\gradlew.bat" :app:assembleRelease
if errorlevel 1 ( pause & exit /b 1 )
if not exist apk mkdir apk
copy /y "app\build\outputs\apk\release\app-release.apk" "apk\GlassKeyboard.apk"
pause
