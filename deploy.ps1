# 编译 -> 安装 -> 重启目标 App -> 抓日志，一条龙
# 用法: powershell -ExecutionPolicy Bypass -File deploy.ps1
$ErrorActionPreference = "Stop"

$ADB     = "D:\Tools\platform-tools\adb.exe"
$PKG     = "com.shenghuayule.dcbase"
$MODULE  = "com.chicluo.dctools"
$APK     = "E:\git\dc-app-module\build\dctools.apk"
$CLI     = "/data/adb/modules/zygisk_vector/cli"

function Step($m) { Write-Host "==> $m" -ForegroundColor Cyan }

Step "build"
& powershell -NoProfile -ExecutionPolicy Bypass -File "E:\git\dc-app-module\build.ps1"
if ($LASTEXITCODE -ne 0) { throw "build failed" }

Step "install"
& $ADB install -r $APK | Select-Object -Last 1

Step "ensure enabled + scope"
& $ADB shell "su -c 'sh $CLI modules enable $MODULE'" | Out-Null
& $ADB shell "su -c 'sh $CLI scope set $MODULE $PKG/0'" | Out-Null

Step "restart $PKG"
& $ADB shell "am force-stop $PKG" | Out-Null
& $ADB logcat -c | Out-Null
Start-Sleep -Seconds 1
& $ADB shell "monkey -p $PKG -c android.intent.category.LAUNCHER 1" | Out-Null
Start-Sleep -Seconds 12

Step "module log"
& $ADB logcat -d | Select-String -Pattern "DC-Tools" | ForEach-Object { $_.Line }

Step "token file"
& $ADB shell "ls -la /sdcard/Android/data/$PKG/files/ 2>/dev/null"
