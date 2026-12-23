$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$appDir = Join-Path $root 'app'
$srcDir = Join-Path $appDir 'src\main\java'
$resDir = Join-Path $appDir 'src\main\res'
$manifest = Join-Path $appDir 'src\main\AndroidManifest.xml'
$buildDir = Join-Path $root 'build'
$outApk = Join-Path $root 'EVNavWrapper.apk'

$sdk = if ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } elseif ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }
$platformJar = Join-Path $sdk 'platforms\android-33\android.jar'
if (-not (Test-Path $platformJar)) {
    $platformJar = Join-Path $sdk 'platforms\android-34\android.jar'
}
if (-not (Test-Path $platformJar)) {
    $platDir = Get-ChildItem (Join-Path $sdk 'platforms') -Directory | Where-Object { $_.Name -match '^android-\d+$' } | Sort-Object { [int]($_.Name -replace '^android-','') } -Descending | Select-Object -First 1
    if (-not $platDir) { throw "No Android platform found in $sdk\platforms" }
    $platformJar = Join-Path $platDir.FullName 'android.jar'
}
$btRoot = Join-Path $sdk 'build-tools'
$btDir = Get-ChildItem $btRoot -Directory | Sort-Object Name -Descending | Select-Object -First 1
if (-not $btDir) { throw "No Android build-tools found in $btRoot" }

$aapt2 = Join-Path $btDir.FullName 'aapt2.exe'
$d8 = Join-Path $btDir.FullName 'd8.bat'
$zipalign = Join-Path $btDir.FullName 'zipalign.exe'
$apksigner = Join-Path $btDir.FullName 'apksigner.bat'

$javaCmd = Get-Command javac -ErrorAction SilentlyContinue
if ($javaCmd) {
    $jdkBin = Split-Path -Parent $javaCmd.Source
} elseif ($env:JAVA_HOME) {
    $jdkBin = Join-Path $env:JAVA_HOME 'bin'
} else {
    $temurin = Get-ChildItem 'C:\Program Files\Eclipse Adoptium' -Directory -ErrorAction SilentlyContinue | Sort-Object Name -Descending | Select-Object -First 1
    if (-not $temurin) { throw 'JDK 17+ not found. Set JAVA_HOME or install a JDK.' }
    $jdkBin = Join-Path $temurin.FullName 'bin'
}
$javac = Join-Path $jdkBin 'javac.exe'
$keytool = Join-Path $jdkBin 'keytool.exe'
$env:JAVA_HOME = Split-Path -Parent $jdkBin
$env:Path = "$jdkBin;$env:Path"

Write-Host "Using JDK: $jdkBin"
Write-Host "Using SDK: $sdk (build-tools $($btDir.Name))"

if (Test-Path $buildDir) { Remove-Item $buildDir -Recurse -Force }
New-Item -ItemType Directory -Force -Path "$buildDir\res_compiled", "$buildDir\gen", "$buildDir\classes", "$buildDir\dex" | Out-Null

# 1. Compile and link resources with aapt2
& $aapt2 compile --dir $resDir -o "$buildDir\res_compiled\res.zip"
if ($LASTEXITCODE -ne 0) { throw 'aapt2 compile failed' }

& $aapt2 link -I $platformJar --manifest $manifest --java "$buildDir\gen" -o "$buildDir\unsigned.apk" "$buildDir\res_compiled\res.zip"
if ($LASTEXITCODE -ne 0) { throw 'aapt2 link failed' }

# 2. Compile Java sources (Java 8 bytecode with Android lambda stubs for d8)
$lambdaStubs = Join-Path $btDir.FullName 'core-lambda-stubs.jar'
$bootCp = "$platformJar;$lambdaStubs"
$javaFiles = @(Get-ChildItem $srcDir, "$buildDir\gen" -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName)
& $javac -encoding UTF-8 -source 8 -target 8 -bootclasspath $bootCp -classpath $platformJar -d "$buildDir\classes" $javaFiles
if ($LASTEXITCODE -ne 0) { throw 'javac failed' }

# 3. Convert .class files to DEX with d8
$classFiles = @(Get-ChildItem "$buildDir\classes" -Recurse -Filter '*.class' | Select-Object -ExpandProperty FullName)
& $d8 --min-api 29 --lib $platformJar --output "$buildDir\dex" $classFiles
if ($LASTEXITCODE -ne 0) { throw 'd8 failed' }

# 4. Pack classes.dex into unsigned APK using .NET ZipArchive (no Python dependency)
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
Copy-Item -Path "$buildDir\unsigned.apk" -Destination "$buildDir\unaligned.apk" -Force
$zip = [System.IO.Compression.ZipFile]::Open("$buildDir\unaligned.apk", [System.IO.Compression.ZipArchiveMode]::Update)
try {
    [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
        $zip,
        "$buildDir\dex\classes.dex",
        'classes.dex',
        [System.IO.Compression.CompressionLevel]::Optimal
    ) | Out-Null
} finally {
    $zip.Dispose()
}

# 5. Align APK
& $zipalign -f -p 4 "$buildDir\unaligned.apk" "$buildDir\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw 'zipalign failed' }

# 6. Sign APK
# For release builds, set KEYSTORE_PATH, KEYSTORE_ALIAS, KEYSTORE_PASS, and optionally KEY_PASS.
# Otherwise, a local gitignored debug.keystore is generated automatically.
if ($env:KEYSTORE_PATH) {
    $ks = $env:KEYSTORE_PATH
    $alias = if ($env:KEYSTORE_ALIAS) { $env:KEYSTORE_ALIAS } else { throw 'KEYSTORE_ALIAS must be set when KEYSTORE_PATH is set.' }
    $storePass = if ($env:KEYSTORE_PASS) { $env:KEYSTORE_PASS } else { throw 'KEYSTORE_PASS must be set when KEYSTORE_PATH is set.' }
    $keyPass = if ($env:KEY_PASS) { $env:KEY_PASS } else { $storePass }
} else {
    $ks = Join-Path $root 'debug.keystore'
    $alias = 'androiddebugkey'
    $storePass = 'android'
    $keyPass = 'android'
    if (-not (Test-Path $ks)) {
        $prevPref = $ErrorActionPreference
        $ErrorActionPreference = 'Continue'
        & $keytool -genkeypair -keystore $ks -alias $alias -keyalg RSA -keysize 2048 -validity 10000 -storepass $storePass -keypass $keyPass -dname 'CN=Android Debug,O=Android,C=US' 2>&1 | Out-Host
        $ktExit = $LASTEXITCODE
        $ErrorActionPreference = $prevPref
        if ($ktExit -ne 0) { throw "keytool failed ($ktExit)" }
    }
}

& $apksigner sign --ks $ks --ks-key-alias $alias --ks-pass "pass:$storePass" --key-pass "pass:$keyPass" --out $outApk "$buildDir\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw 'apksigner sign failed' }

& $apksigner verify --print-certs $outApk
if ($LASTEXITCODE -ne 0) { throw 'apksigner verify failed' }

$sizeKb = [math]::Round((Get-Item $outApk).Length / 1024, 1)
Write-Host "BUILD SUCCESS: $outApk ($sizeKb KB)"
