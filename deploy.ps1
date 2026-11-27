# 编译 -> 安装 -> 重启目标 App -> 抓日志，一条龙
# 用法: powershell -ExecutionPolicy Bypass -File deploy.ps1
$ErrorActionPreference = "Stop"

$ADB     = "D:\Tools\platform-tools\adb.exe"
$PKG     = "com.shenghuayule.dcbase"
$MODULE  = "io.github.chicluo.dctools"
$APK     = "E:\git\dc-app-module\build\dctools.apk"
$CLI     = "/data/adb/modules/zygisk_vector/cli"

function Step($m) { Write-Host "==> $m" -ForegroundColor Cyan }

Step "build"
& powershell -NoProfile -ExecutionPolicy Bypass -File "E:\git\dc-app-module\build.ps1"
if ($LASTEXITCODE -ne 0) { throw "build failed" }

Step "install"
# 别用 `adb install | Select-Object -Last 1`：Select-Object -Last 要等流结束，
# 而 adb 的 Streamed Install 经常装完不退出，于是整个脚本卡死在那儿。
# 这里改 --no-streaming + 硬超时，装没装上靠 versionCode 验证，不靠退出码。
$proc = Start-Process -FilePath $ADB `
    -ArgumentList @("install", "-r", "--no-streaming", $APK) `
    -PassThru -WindowStyle Hidden
if (-not $proc.WaitForExit(90000)) {
    try { $proc.Kill() } catch { }
    Write-Host "  adb install 超时，继续用 versionCode 判断是否装上" -ForegroundColor Yellow
}

$dump = (& $ADB shell "dumpsys package $MODULE" 2>$null) -join "`n"
if ($dump -notmatch "versionCode=(\d+)") {
    throw "安装验证失败：查不到 $MODULE 的 versionCode"
}
$vc = $Matches[1]
Write-Host "  已安装 versionCode=$vc（期望 110）" -ForegroundColor Green
if ($vc -ne "110") { throw "版本不对：装的是 $vc，期望 110" }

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
