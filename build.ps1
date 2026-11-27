# Build the DC Tools Xposed module APK.
# Requires: JDK 21, Android SDK (platform-34 android.jar + build-tools 34.0.0)
# Usage: powershell -ExecutionPolicy Bypass -File build.ps1

$ErrorActionPreference = "Stop"

$JAVA_HOME = "D:\Tools\jdk21\jdk-21.0.13+9"
$SDK       = "D:\Tools\android-sdk"
$BT        = "$SDK\build-tools\37.0.0"
$ANDROID   = "$SDK\platforms\android-34\android.jar"

# d8.bat / apksigner.bat 这些是批处理，靠环境变量找 java，必须导出
$env:JAVA_HOME = $JAVA_HOME
$env:PATH = "$JAVA_HOME\bin;$env:PATH"
if (-not $env:DSH_PYTHON) {
    $env:DSH_PYTHON = "D:\Tools\python312\python.exe"
}

$ROOT    = $PSScriptRoot
$STUB    = "$ROOT\stub"
$SRC     = "$ROOT\src"
$BUILD   = "$ROOT\build"
$KS      = "$BUILD\dc.p12"

$STORE_PASS = "dctools123"
$KEY_ALIAS  = "dc"

function Step($msg) { Write-Host "==> $msg" -ForegroundColor Cyan }

# ---- 0. sanity ----
foreach ($p in @($ANDROID, "$BT\d8.bat", "$BT\aapt.exe", "$BT\apksigner.bat", "$BT\zipalign.exe")) {
    if (-not (Test-Path $p)) { throw "missing dependency: $p" }
}

New-Item -ItemType Directory -Path $BUILD -Force | Out-Null

# ---- 1. compile xposed API stubs ----
# 老的 de.robv.android.xposed stub 已弃用（Vector 2.x 里是空壳，见 XPOSED-API-01），
# 改为直接依赖 libxposed API 102 的 classes.jar。
Step "check libxposed api"
$LIBXPOSED = "$ROOT\libs\libxposed-api.jar"
if (-not (Test-Path $LIBXPOSED)) { throw "missing $LIBXPOSED (extract classes.jar from api-102.0.0.aar)" }

# ---- 2. compile module ----
Step "compile module"
$cls = "$BUILD\classes"
if (Test-Path $cls) { Remove-Item $cls -Recurse -Force }
New-Item -ItemType Directory -Path $cls -Force | Out-Null
$srcFiles = Get-ChildItem $SRC -Recurse -Filter *.java | Select-Object -ExpandProperty FullName
& "$JAVA_HOME\bin\javac.exe" -encoding UTF-8 --release 11 -nowarn -cp "$ANDROID;$LIBXPOSED" -d $cls $srcFiles
if ($LASTEXITCODE -ne 0) { throw "javac module failed" }

# ---- 3. dex ----
Step "d8"
$dexOut = "$BUILD\dex"
if (Test-Path $dexOut) { Remove-Item $dexOut -Recurse -Force }
New-Item -ItemType Directory -Path $dexOut -Force | Out-Null
$classFiles = Get-ChildItem $cls -Recurse -Filter *.class | Select-Object -ExpandProperty FullName
& "$BT\d8.bat" --min-api 26 --lib $ANDROID --output $dexOut $classFiles
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

# ---- 4. aapt package (manifest + res + assets) ----
Step "aapt package"
$base = "$BUILD\base.apk"
if (Test-Path $base) { Remove-Item $base -Force }
# assets 目录可以没有（新 API 的模块元数据在 META-INF/xposed/，不依赖 assets）
$aaptArgs = @(
    "package", "-f",
    "-M", "$ROOT\AndroidManifest.xml",
    "-S", "$ROOT\res",
    "-I", $ANDROID,
    "-F", $base
)
if (Test-Path "$ROOT\assets") { $aaptArgs += @("-A", "$ROOT\assets") }
& "$BT\aapt.exe" $aaptArgs
if ($LASTEXITCODE -ne 0) { throw "aapt failed" }

# ---- 5. add classes.dex ----
Step "pack classes.dex"
& "$env:DSH_PYTHON" "$ROOT\tools\pack_dex.py"
if ($LASTEXITCODE -ne 0) { throw "pack dex failed" }

# ---- 6. keystore ----
if (-not (Test-Path $KS)) {
    Step "generate keystore"
    & "$JAVA_HOME\bin\keytool.exe" -genkeypair -v -keystore $KS -storetype PKCS12 `
        -alias $KEY_ALIAS -keyalg RSA -keysize 2048 -validity 10000 `
        -storepass $STORE_PASS -keypass $STORE_PASS `
        -dname "CN=DC Tools, OU=Dev, O=Chicluo, L=City, ST=State, C=CN"
    if ($LASTEXITCODE -ne 0) { throw "keytool failed" }
}

# ---- 7. align + sign ----
Step "zipalign + sign"
$aligned = "$BUILD\aligned.apk"
$signed  = "$BUILD\dctools.apk"
& "$BT\zipalign.exe" -f 4 "$BUILD\unsigned.apk" $aligned
& "$BT\apksigner.bat" sign --ks $KS --ks-pass "pass:$STORE_PASS" --ks-key-alias $KEY_ALIAS `
    --key-pass "pass:$STORE_PASS" --out $signed $aligned
if ($LASTEXITCODE -ne 0) { throw "sign failed" }

Step "done"
Get-Item $signed | Select-Object FullName, Length
