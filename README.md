# Verifier

Android 原生（Kotlin + Jetpack Compose）双因素验证器（2FA / OTP）。功能对标 Aegis、Stratum（原 Authenticator Pro），**完全离线**：不申请网络权限，密钥只存在本机加密保险库里，任何数据都不会被上传。

[English README](README.en.md) · [测试报告 / Test Report](docs/TEST-REPORT.md) · [更新日志](CHANGELOG.md)

## 功能

### 验证码算法
- **TOTP**（RFC 6238，时间驱动）
- **HOTP**（RFC 4226，计数器驱动，可手动递增，可选择复制后是否自动递增）
- **Steam Guard**（5 位专用字母表）
- **Yandex.Key**（8 位自定义字母表）
- **mOTP / Mobile-OTP**（MD5 + PIN，10 秒有效期）
- 哈希：SHA1 / SHA256 / SHA512 / MD5；位数 4–10；周期 1–3600 秒

### 保险库
- 整库 **AES-256-GCM** 加密，密钥由 **PBKDF2-HMAC-SHA512** 派生（低版本系统回退 SHA1），迭代数记录在文件头，旧库按原参数解密
- 生物识别解锁：主密码密钥由 Android Keystore 硬件密钥包裹，指纹 / 面容通过后才释放
- 离开应用自动锁定（立即 / 30s / 1min / 5min / 15min）、息屏锁定
- 防截屏 / 防录屏 / 最近任务隐藏（FLAG_SECURE）
- 剪贴板复制后定时清除（15s / 30s / 60s / 120s）

### 添加账户
- 相机实时扫码（CameraX + ZXing，带手电筒，预览圆角裁切）
- 相册图片识别二维码
- 手动输入 Base32 密钥，可一键随机生成
- 粘贴 `otpauth://` 链接（多行批量）、`otpauth-migration://`（Google Authenticator 迁移）
- **CSV 导入**：Aegis 或通用 `issuer,account,secret` 导出文件，支持表头与引号字段
- 系统「分享」文本或二维码图片到 Verifier

### 管理与界面
- 分组、标签、收藏、搜索（匹配发行方 / 账户 / 备注 / 标签）
- 三种列表视图（标准 / 紧凑 / 磁贴），自定义顺序 / 名称 / 账户 / 收藏优先排序
- 多选批量：收藏、移动分组、删除
- 验证码分组显示、10 秒内自动重新隐藏、倒计时条（≤5 秒变红并同步码色）
- 自定义图标（相册选图 → 144px PNG → base64 存入加密库）
- **10 种语言**：简体中文、繁體中文、客家话、English、日本語、한국어、Русский、Français、Deutsch、Español；默认按系统 Locale 自动判定，也可手动指定
- 主题跟系统 / 浅色 / 深色，Material You 动态取色
- **设备信息页**：Build 字段、/proc/cpuinfo、频率、内存、存储、屏幕与刷新率、电池、相机、传感器、root / SELinux 痕迹、GLES 等，全部本机读取，右下角手机图标进入
- 页面切换动画（AnimatedContent + 列表 animateItem）

### 备份与迁移
- 导出加密备份（独立备份密码，AES-256-GCM）
- 导出明文 JSON（含密钥，界面明确警告）
- 导出 Aegis 兼容 JSON（可直接被 Aegis 导入）
- 导入 Verifier 备份 / Aegis 明文或加密容器（scrypt + AES-256-GCM 槽位）/ otpauth 文本 / CSV
- **合并导入**开关：按 发行方+账户+密钥 去重，保留现有分组与收藏
- 导出全部 otpauth 链接；单账户二维码（2048×2048 PNG，落盘缓存，退出不丢）
- 主界面备份提醒：加密状态下超过 30 天未导出会提示

## 安全说明

- 应用没有 `INTERNET` 权限，代码中不存在任何上传逻辑。
- 保险库文件位于应用私有目录 `files/verifier.vault`，备份导出由用户主动触发。
- 生物识别流程：Keystore 密钥（不可导出）加密保险库密钥，`BiometricPrompt` 验证通过后解密。设备重置或删除指纹会使包裹失效，此时用主密码解锁即可。
- 忘记主密码无法找回（这是设计目标）。请务必定期导出加密备份并保管好备份密码。
- 支持的 `otpauth` 参数：`secret`、`issuer`、`algorithm`、`digits`、`period`、`counter`、`encoder=steam|yandex`。
- 因为不联网，应用**没有崩溃自动上报**；崩溃日志在应用内可截图反馈。

## 构建

环境：JDK 17、Android SDK platform 35、build-tools 35.0.0，用仓库自带 Gradle wrapper 即可。

```bash
./gradlew assembleDebug     # app/build/outputs/apk/debug/app-debug.apk
./gradlew bundleRelease     # app/build/outputs/bundle/release/app-release.aab
```

debug 包名带 `.debug` 后缀（`com.totp.project.debug`），可与正式包共存，数据互不影响。

## 签名与发布

1. 生成自己的签名（**切勿提交进仓库**）：

```bash
keytool -genkeypair -v -keystore verifier-release.jks -alias verifier \
  -keyalg RSA -keysize 4096 -validity 10000
```

2. 复制 `keystore.properties.example` 为 `keystore.properties`（已被 `.gitignore` 排除），填入路径与密码
3. `./gradlew assembleRelease bundleRelease`
4. 保存 `app/build/outputs/mapping/release/mapping.txt` 用于崩溃回溯

没有 `keystore.properties` 时 release **不会签名**，也不会回落到 debug 证书——刻意如此，避免把 debug 签名包当正式版发出去。

## 代码结构

```
app/src/main/kotlin/com/totp/project/
├── VerifierApp.kt          应用初始化、崩溃捕获
├── MainActivity.kt         FragmentActivity、requestCode 转发、崩溃报告页
├── ShareImportActivity.kt  接收系统分享
├── otp/                    OTP 算法、URI 解析、Aegis 互导、二维码生成、CSV 导入
├── data/VaultStore.kt      加密保险库读写、导入导出、合并策略
├── security/               加密原语、生物识别、设置持久化
├── scan/                   CameraX 预览与 ZXing 解码
├── util/                   剪贴板、ActivityResult 兼容层、图标处理
└── ui/                     Compose 界面、i18n、设备信息页
```

硬约定（详见 [CONTRIBUTING.md](CONTRIBUTING.md)）：界面文字统一走 `ui/Text` 包装以触发翻译；重型操作必须放后台线程；`OtpEntry` 新增字段必须同时改 `toJson` / `fromJson`。

## 版本

1.0.27 · minSdk 24 · targetSdk 35 · 详见 [CHANGELOG.md](CHANGELOG.md)

## 许可

代码以 **GNU General Public License v3.0** 发布，全文见 [LICENSE](LICENSE)。

「Verifier」名称、应用图标与 HWCFA 标志的商标及著作权仍归原作者所有，**不随代码许可一并授权**；分叉版本请更换名称与图标。第三方依赖遵循各自许可（ZXing: Apache-2.0，Bouncy Castle: MIT 风格，AndroidX / Compose: Apache-2.0）。
