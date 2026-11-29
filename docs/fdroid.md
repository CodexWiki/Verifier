# F-Droid 上架备忘

F-Droid 收的是"自己从源码构建"的 FLOSS 应用，审核重点跟应用商店不同。

## 硬性条件（本仓库当前状态）

| 条件 | 状态 |
| --- | --- |
| 完整可构建源码 + 开源许可 | ✅ GPL-3.0，`./gradlew assembleDebug` 可直接构建 |
| 无专有依赖 | ✅ ZXing / Bouncy Castle / AndroidX 均为宽松许可 |
| 无跟踪 / 无网络 | ✅ 未申请 `INTERNET` 权限 |
| 无预编译二进制入库 | ✅ `build/`、`*.apk` 已被 `.gitignore` 排除 |
| 可复现构建 | ⚠️ 需固定 `build-tools` 版本并在 metadata 中声明 `srclibs` / `build:` 参数 |

## 需要准备的 metadata

```
metadata/com.verifier.yml
├── Categories: Security
├── License: GPL-3.0-or-later
├── SourceCode: <仓库地址>
├── IssueTracker: <issues 地址>
├── AutoUpdateMode: Version
├── UpdateCheckMode: Tags
└── Builds:
    - versionName: '1.0.23'
      versionCode: 13
      commit: v1.0.23
      subdir: app
      gradle:
        - yes
```

`fastlane/metadata/android/en-US/` 下需要 `title.txt`、`short_description.txt`、`full_description.txt` 与至少两张截图。

## 提交前自查

1. 打 tag 并在干净目录克隆后能一次构建成功
2. 不发预编译 APK 链接，F-Droid 只认源码构建
3. 应用内不能出现"推荐下载我们的商店版本"之类指向外部渠道的文案
