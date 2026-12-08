# 九羁绊助手

面向 TFT Set 19 的离线阵容查询器。应用包含阵容模板、已有英雄补位与换人、合作名单、纹章和阵容码。简体中文、繁體中文和 English 可在应用内切换。

## 安装

从 [v1.0.1 发布页](https://github.com/lllhs336227/nine-traits/releases/tag/v1.0.1) 下载 `NineTraits-1.0.1.apk`，在安卓手机上打开并按系统提示安装。进入规划页后，设置至少三位合作英雄，或点「跳过」直接查看阵容。本局设定保存在应用本地。

## 构建和测试

使用 Android SDK 36 和 Build Tools 35.0.0。用 JDK 21 运行包含 API 36 启动检查的单元测试。Windows 下若 JDK 或 Gradle 测试进程无法读取含中文的项目路径，可通过指向项目的 ASCII 路径目录联接运行以下命令。

```powershell
.\gradlew.bat :app:testReleaseUnitTest :app:assembleRelease
```

构建后的未签名文件位于 `app/build/outputs/apk/release/app-release-unsigned.apk`。后续发布用 `-PreleaseVersionCode=4` 等参数递增版本号，并继续使用原始发行签名。首版的密钥和口令保存在当前 Windows 用户的文档目录 `NineTraitsSigning`，请与对外分发的 APK 分开保管。

```powershell
$sdk = $env:ANDROID_HOME
$signer = Join-Path $sdk 'build-tools\35.0.0\apksigner.bat'
$signing = Join-Path ([Environment]::GetFolderPath('MyDocuments')) 'NineTraitsSigning'
$env:NINE_TRAITS_STORE_PASS = [IO.File]::ReadAllText((Join-Path $signing 'signing-password.txt')).Trim()
try {
    New-Item -ItemType Directory -Force release | Out-Null
    & $signer sign --ks (Join-Path $signing 'nine-traits.p12') --ks-key-alias nine-traits `
        --ks-pass env:NINE_TRAITS_STORE_PASS --v4-signing-enabled false `
        --out release\NineTraits-release.apk app\build\outputs\apk\release\app-release-unsigned.apk
    if ($LASTEXITCODE) { throw 'APK signing failed' }
} finally {
    Remove-Item Env:NINE_TRAITS_STORE_PASS
}
& $signer verify --verbose release\NineTraits-release.apk
```

有已启动的安卓测试设备时，可运行 `.\gradlew.bat :app:connectedDebugAndroidTest`。测试覆盖跳过合作、查询推荐、复制与导入阵容码、新开一局及撤销。

## 赛季数据

`app/src/main/assets/set19.json` 随 APK 发布，记录英雄、羁绊阈值、阵容模板、合作名单和阵容码映射。数据和测试样本以 2026 年 12 月 7 日取得的公开查询器为参照。英雄头像来自同一网页，以 WebP 格式随 APK 发布。应用标志和界面为独立设计。更新数据时，重跑网页结果对照测试并发布新 APK。

[斯米奇九羁绊查询器](https://smeech9.pages.dev/)
