# 构建与测试说明

本目录是 JEV-Stream 2.2.1 的 Android 源码（Java，无 Gradle 工程，直接调用 Android SDK 工具链构建）。

## 目录

```
source/
  AndroidManifest.xml
  src/com/jev/stream/…       核心管线 + UI（JEV / 门控 / 校验层 / 上下文层 / 翻译 / 读屏 / 输出）
  tests/com/jev/stream/test/ 纯 JVM 测试（129 项，不依赖 Android 运行时）
  res/                       mipmap / strings / styles / 无障碍配置
  assets/                    离线训练库（.tsv.gz，App 运行时从 AssetManager 读取）
  qa/REPORT.md               2.2 测试与修复报告
  qa/test-output.txt         129 项测试输出
script/
  build.ps1                  一键构建：R.java → javac → d8 → aapt 打包 → 写入 dex/assets → zipalign → 签名
```

## 环境

- Windows + PowerShell 5.1+
- JDK 21（`JAVA_HOME`）
- Android SDK Platform `android-35` 的 `android.jar`（`ANDROID_JAR`）
- Android SDK Build-Tools（含 `aapt` / `d8` / `zipalign` / `apksigner`，`BUILD_TOOLS`）

## 构建 APK

```powershell
$env:JAVA_HOME   = "C:\Program Files\Eclipse Adoptium\jdk-21"
$env:ANDROID_JAR = "$env:LOCALAPPDATA\Android\Sdk\platforms\android-35\android.jar"
$env:BUILD_TOOLS = "$env:LOCALAPPDATA\Android\Sdk\build-tools\35.0.0"
./script/build.ps1 -Source ./source -Out ./build -Version 2.2.1
```

产物：`build/JEV-Stream-2.2.1-signed.apk`。

> 构建注意：`aapt package -A assets` 会把 `.gz` 资产自动解压并去掉 `.gz` 后缀，而 App 读取的是 `*.tsv.gz`。所以脚本用「打包资源时不带 `-A`，再以原始字节把 assets 逐个写回 APK」的方式处理。

## 运行单元测试（纯 JVM，不需要模拟器）

```powershell
$jdk = $env:JAVA_HOME
$jar = $env:ANDROID_JAR
javac -source 8 -target 8 -bootclasspath $jar -encoding UTF-8 -nowarn -d build/classes (Get-ChildItem source/src -Recurse -Filter *.java).FullName
javac -source 8 -target 8 -bootclasspath $jar -encoding UTF-8 -nowarn -cp build/classes -d build/test-classes (Get-ChildItem source/tests -Recurse -Filter *.java).FullName
java -cp "build/classes;build/test-classes" com.jev.stream.test.Main
```

期望输出：`total 129 · passed 129 · failed 0`。

## 说明

- 离线训练库为英→中方向；泰米尔语仅用于「语言切换」演示的少量硬编码句对。
- 云端流式翻译引擎通过设置页配置 endpoint / key / model 启用（默认关闭，保证离线可跑）。
- 无障碍读屏只读取文本节点，不截图、不上传屏幕内容。
