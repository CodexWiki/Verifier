# 参与开发

## 构建

```bash
# 需要 JDK 17 + Android SDK platform 35 / build-tools 35.0.0
./gradlew assembleDebug        # 产出 app/build/outputs/apk/debug/app-debug.apk
./gradlew bundleRelease        # 产出 AAB（需要根目录 keystore.properties 才会签名）
```

如果 Maven Central 拉取慢，可把 `settings.gradle.kts` 里的仓库改成本地镜像。

## 提交前的自检清单

1. `./gradlew assembleDebug` 必须通过，不允许把编译失败的提交推上来
2. 新增或修改的中文界面文案，要同时补进 `ui/i18n/Translations.kt` 的 `EN` 表（繁体可留待统一转换）
3. 不要提交 `keystore.properties`、`*.jks`、`mapping.txt`、`build/`、`.gradle/`
4. 改动加密相关代码（`security/`、`data/VaultStore.kt`）时，必须保证能解开旧版本导出的备份文件
5. 改动 `OtpEntry` 字段时，必须同时改 `toJson` / `fromJson`，否则旧库读取会丢数据

## 代码约定

- 全部界面文字必须走 `com.totp.project.ui.Text`（已在 `ui/TrText.kt` 里包装），不要直接 `import androidx.compose.material3.Text`，否则翻译会漏
- 非 Composable 场景（Snackbar、Toast、无障碍描述）用 `msg("...")`
- 任何可能阻塞超过 16ms 的操作（密钥派生、文件读写、导出）必须放到 `Dispatchers.IO` / `Dispatchers.Default`
- 不要给 App 添加网络权限。这是设计承诺，不是待办事项

## 报告问题

请附：设备型号、系统版本、复现步骤、崩溃页截图（应用内有「崩溃日志」页，可直接截图）。
