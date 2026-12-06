<#
  JEV-Stream 构建脚本（Windows / PowerShell）

  依赖：
   - JDK 21（提供 javac / jar / keytool）
   - Android SDK platform 里的 android.jar（API 35）
   - Android build-tools（aapt / d8 / zipalign / apksigner）

  用法示例：
    $env:JAVA_HOME   = "C:\Program Files\Eclipse Adoptium\jdk-21"
    $env:ANDROID_JAR = "$env:LOCALAPPDATA\Android\Sdk\platforms\android-35\android.jar"
    $env:BUILD_TOOLS = "$env:LOCALAPPDATA\Android\Sdk\build-tools\35.0.0"
    ./script/build.ps1 -Source ./source -Out ./build -Version 2.2.1

  产物：build/JEV-Stream-<Version>-signed.apk
#>
param(
    [string]$Source = "./source",
    [string]$Out = "./build",
    [string]$Version = "2.2.1",
    [string]$KeyStore = "",
    [string]$KSPass = "jevstream2026",
    [string]$Alias = "jev"
)

$ErrorActionPreference = 'Continue'
$PSNativeCommandUseErrorActionPreference = $false

$jdk = $env:JAVA_HOME
$androidJar = $env:ANDROID_JAR
$bt = $env:BUILD_TOOLS
if (-not $jdk) { throw "请设置 JAVA_HOME" }
if (-not $androidJar -or -not (Test-Path $androidJar)) { throw "请设置 ANDROID_JAR 指向 android.jar" }
if (-not $bt -or -not (Test-Path (Join-Path $bt 'aapt.exe'))) { throw "请设置 BUILD_TOOLS 指向 build-tools 目录" }

$src = (Resolve-Path $Source).Path
$outDir = [System.IO.Path]::GetFullPath($Out)
New-Item -ItemType Directory -Force -Path $outDir | Out-Null
$gen = Join-Path $outDir 'gen'
$classes = Join-Path $outDir 'classes'
$dexDir = Join-Path $outDir 'dex'
if (Test-Path $gen) { Remove-Item $gen -Recurse -Force }
if (Test-Path $classes) { Remove-Item $classes -Recurse -Force }
if (Test-Path $dexDir) { Remove-Item $dexDir -Recurse -Force }
New-Item -ItemType Directory -Force -Path $gen, $classes, $dexDir | Out-Null

if (-not $KeyStore) { $KeyStore = Join-Path $outDir 'jev-release.keystore' }
if (-not (Test-Path $KeyStore)) {
    & "$jdk\bin\keytool.exe" -genkeypair -keystore $KeyStore -alias $Alias -keyalg RSA -keysize 2048 -validity 10000 `
        -storepass $KSPass -keypass $KSPass `
        -dname "CN=JEV Stream, OU=Zhihu Hackathon, O=JEV, L=Macau, ST=Macau, C=CN" -storetype PKCS12 2>&1 | Out-Null
}

Write-Host "== 1. R.java =="
& "$bt\aapt.exe" package -f -m -J $gen -M "$src\AndroidManifest.xml" -S "$src\res" -I $androidJar
if ($LASTEXITCODE -ne 0) { throw "aapt R.java 失败" }

Write-Host "== 2. javac =="
$srcs = @()
$srcs += (Get-ChildItem "$src\src" -Recurse -Filter *.java).FullName
$srcs += (Get-ChildItem $gen -Recurse -Filter *.java).FullName
& "$jdk\bin\javac.exe" -source 8 -target 8 -bootclasspath $androidJar -encoding UTF-8 -nowarn -d $classes $srcs
if ($LASTEXITCODE -ne 0) { throw "javac 失败" }

Write-Host "== 3. d8 =="
$classesJar = Join-Path $outDir 'classes.jar'
if (Test-Path $classesJar) { Remove-Item $classesJar -Force }
& "$jdk\bin\jar.exe" cf $classesJar -C $classes .
if ($LASTEXITCODE -ne 0) { throw "jar 打包失败" }
& "$bt\d8.bat" --min-api 24 --lib $androidJar --output $dexDir $classesJar
if ($LASTEXITCODE -ne 0) { throw "d8 失败" }

Write-Host "== 4. 资源打包（不含 assets）=="
$base = Join-Path $outDir 'base-unsigned.apk'
if (Test-Path $base) { Remove-Item $base -Force }
& "$bt\aapt.exe" package -f -M "$src\AndroidManifest.xml" -S "$src\res" -I $androidJar -F $base
if ($LASTEXITCODE -ne 0) { throw "aapt package 失败" }

Write-Host "== 5. 写入 classes.dex 与 assets（原样保留 .gz 文件名）=="
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open($base, [System.IO.Compression.ZipArchiveMode]::Update)
$oldDex = $zip.Entries | Where-Object { $_.FullName -eq 'classes.dex' }
if ($oldDex) { $oldDex.Delete() }
[System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, (Join-Path $dexDir 'classes.dex'), 'classes.dex',
    [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
# 重要：aapt 会把 .gz 资产自动解压并去掉后缀，而 App 读取的是 *.tsv.gz，所以这里用原始字节逐个写入。
foreach ($f in Get-ChildItem "$src\assets" -File) {
    $name = "assets/" + $f.Name
    $old = $zip.Entries | Where-Object { $_.FullName -eq $name }
    if ($old) { $old.Delete() }
    [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $f.FullName, $name,
        [System.IO.Compression.CompressionLevel]::NoCompression) | Out-Null
}
$zip.Dispose()

Write-Host "== 6. zipalign =="
$aligned = Join-Path $outDir 'base-aligned.apk'
if (Test-Path $aligned) { Remove-Item $aligned -Force }
& "$bt\zipalign.exe" -p -f 4 $base $aligned
if ($LASTEXITCODE -ne 0) { throw "zipalign 失败" }

Write-Host "== 7. 签名 =="
$final = Join-Path $outDir "JEV-Stream-$Version-signed.apk"
if (Test-Path $final) { Remove-Item $final -Force }
& "$bt\apksigner.bat" sign --ks $KeyStore --ks-key-alias $Alias `
    --ks-pass "pass:$KSPass" --key-pass "pass:$KSPass" --out $final $aligned
if ($LASTEXITCODE -ne 0) { throw "apksigner 失败" }

Write-Host "== 8. 验证 =="
& "$bt\apksigner.bat" verify --print-certs $final
& "$bt\zipalign.exe" -c -p 4 $final
Write-Host "OUTPUT: $final"
