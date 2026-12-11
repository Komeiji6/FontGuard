param(
    [string]$Jdk = $env:JAVA_HOME,
    [string]$Sdk = $env:ANDROID_SDK_ROOT,
    [string]$Out = ""
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path

$gradle = Get-Content (Join-Path $root "app\build.gradle") -Raw
$versionCode = [regex]::Match($gradle, 'versionCode\s+(\d+)').Groups[1].Value
$versionName = [regex]::Match($gradle, 'versionName\s+"([^"]+)"').Groups[1].Value
if (-not $versionCode -or -not $versionName) {
    throw "Cannot read versionCode/versionName from app/build.gradle"
}
if (-not $Out) {
    $Out = "FontGuard-$versionName.apk"
}

if (-not $Jdk -or -not (Test-Path $Jdk)) {
    throw "JDK not found. Pass -Jdk <jdk17 directory> or set JAVA_HOME."
}
if (-not $Sdk -or -not (Test-Path $Sdk)) {
    throw "Android SDK not found. Pass -Sdk <sdk directory> or set ANDROID_SDK_ROOT."
}

$env:JAVA_HOME = $Jdk
$env:Path = "$Jdk\bin;$env:Path"

$buildTools = Join-Path $Sdk "build-tools\35.0.0"
$androidJar = Join-Path $Sdk "platforms\android-35\android.jar"
$aapt2 = Join-Path $buildTools "aapt2.exe"
$d8 = Join-Path $buildTools "d8.bat"
$zipalign = Join-Path $buildTools "zipalign.exe"
$apksigner = Join-Path $buildTools "apksigner.bat"

$shizukuDir = Join-Path $root "app\libs\shizuku"
New-Item -ItemType Directory -Force -Path $shizukuDir | Out-Null

$mavenBase = "https://repo1.maven.org/maven2"
$aarModules = @(
    @{ Name = "api"; Url = "$mavenBase/dev/rikka/shizuku/api/13.1.5/api-13.1.5.aar" },
    @{ Name = "provider"; Url = "$mavenBase/dev/rikka/shizuku/provider/13.1.5/provider-13.1.5.aar" },
    @{ Name = "aidl"; Url = "$mavenBase/dev/rikka/shizuku/aidl/13.1.5/aidl-13.1.5.aar" },
    @{ Name = "shared"; Url = "$mavenBase/dev/rikka/shizuku/shared/13.1.5/shared-13.1.5.aar" }
)
$annotationJar = Join-Path $shizukuDir "annotation.jar"
$annotationUrl = "https://dl.google.com/dl/android/maven2/androidx/annotation/annotation/1.3.0/annotation-1.3.0.jar"
$cacheDir = Join-Path $env:TEMP "fontguard-shizuku-13.1.5"

if (-not (Test-Path $annotationJar)) {
    Write-Host "Downloading AndroidX annotation..."
    Invoke-WebRequest -UseBasicParsing $annotationUrl -OutFile $annotationJar
}
foreach ($module in $aarModules) {
    $target = Join-Path $shizukuDir ($module.Name + ".jar")
    if (Test-Path $target) { continue }
    Write-Host "Downloading Shizuku $($module.Name)..."
    New-Item -ItemType Directory -Force -Path $cacheDir | Out-Null
    $archive = Join-Path $cacheDir ($module.Name + ".zip")
    $extract = Join-Path $cacheDir $module.Name
    Invoke-WebRequest -UseBasicParsing $module.Url -OutFile $archive
    if (Test-Path $extract) { Remove-Item -Recurse -Force $extract }
    Expand-Archive $archive $extract -Force
    Copy-Item (Join-Path $extract "classes.jar") $target
}

$shizukuJars = @(Get-ChildItem $shizukuDir -Filter *.jar | Select-Object -ExpandProperty FullName)

foreach ($tool in @($aapt2, $d8, $zipalign, $apksigner, $androidJar)) {
    if (-not (Test-Path $tool)) { throw "Missing build tool: $tool" }
}
foreach ($jar in $shizukuJars) {
    if (-not (Test-Path $jar)) { throw "Missing Shizuku library: $jar" }
}

$build = Join-Path $root "build"
$resZip = Join-Path $build "res.zip"
$baseApk = Join-Path $build "base.apk"
$alignedApk = Join-Path $build "aligned.apk"
$genDir = Join-Path $build "gen"
$classesDir = Join-Path $build "classes"
$classesJar = Join-Path $build "classes.jar"
$dexDir = Join-Path $build "dex"
$keystoreDir = Join-Path $root "keystore"
$keystore = Join-Path $keystoreDir "fontguard.jks"
$signed = Join-Path $root $Out

if (Test-Path $build) { Remove-Item -Recurse -Force $build }
New-Item -ItemType Directory -Force -Path $build, $genDir, $classesDir, $dexDir, $keystoreDir | Out-Null

Write-Host "[1/7] aapt2 compile"
& $aapt2 compile --dir (Join-Path $root "app\src\main\res") -o $resZip
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

Write-Host "[2/7] aapt2 link"
& $aapt2 link -o $baseApk -I $androidJar `
    --manifest (Join-Path $root "app\src\main\AndroidManifest.xml") `
    --java $genDir `
    --min-sdk-version 26 --target-sdk-version 35 `
    --version-code $versionCode --version-name $versionName `
    $resZip
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

Write-Host "[3/7] javac"
$sources = @()
$sources += (Join-Path $genDir "io\github\fontguard\R.java")
$sources += (Get-ChildItem -Recurse -Filter *.java (Join-Path $root "app\src\main\java") | ForEach-Object { $_.FullName })
$classpath = $androidJar + ";" + ($shizukuJars -join ";")
& javac -source 8 -target 8 -encoding UTF-8 -nowarn -Xlint:-options `
    -classpath $classpath `
    -d $classesDir $sources
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

Write-Host "[4/7] d8"
& jar cf $classesJar -C $classesDir .
if ($LASTEXITCODE -ne 0) { throw "jar failed" }
& $d8 --min-api 26 --lib $androidJar --output $dexDir $classesJar $shizukuJars
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

Write-Host "[5/7] add classes.dex + zipalign"
& jar uf $baseApk -C $dexDir classes.dex
if ($LASTEXITCODE -ne 0) { throw "jar update failed" }
& $zipalign -f 4 $baseApk $alignedApk
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

Write-Host "[6/7] keystore"
if (-not (Test-Path $keystore)) {
    & keytool -genkeypair -keystore $keystore -alias fontguard `
        -keyalg RSA -keysize 2048 -validity 10000 `
        -storepass fontguard -keypass fontguard `
        -dname "CN=FontGuard, OU=OpenSource, O=FontGuard, L=Beijing, ST=Beijing, C=CN"
    if ($LASTEXITCODE -ne 0) { throw "keytool failed" }
}

Write-Host "[7/7] apksigner"
& $apksigner sign --ks $keystore --ks-key-alias fontguard `
    --ks-pass pass:fontguard --key-pass pass:fontguard `
    --out $signed $alignedApk
if ($LASTEXITCODE -ne 0) { throw "apksigner failed" }

& $apksigner verify --print-certs $signed
if ($LASTEXITCODE -ne 0) { throw "apksigner verify failed" }

Write-Host ""
Write-Host "Built: $signed"
exit 0