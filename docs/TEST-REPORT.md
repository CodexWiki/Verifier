# 测试报告 · Test Report

版本 / Version: **1.0.27** (versionCode 28) · 2026-11-29

---

## 中文

结论：**OTP 算法 48 项向量全部通过，10 种语言码表结构完整；本轮查出 3 类真实缺陷并已修复。**

### 一、自动化测试（已通过）

**1. OTP 算法**
直接编译工程内的 `otp/Base32.kt` 与 `otp/OtpGenerator.kt`，在 JVM 上跑标准向量：

- RFC 4226 附录 D：HOTP 计数器 0–9，共 10 组
- RFC 6238 附录 B：TOTP 在 6 个时间点 × SHA1 / SHA256 / SHA512，共 18 组
- RFC 4648：Base32 编解码 7 组，含空格、小写、`=` 填充容错
- 变体：Steam（5 位）、Yandex（8 位）、mOTP（6 位）长度与字符集校验
- 非法字符必须抛 `IllegalArgumentException`

结果：`48 passed, 0 failed`

**2. 国际化码表审计**
对 10 种语言逐条比对源键（以简体中文原文为键）：

| 语言 | 源键 | 缺失 | 占位符不一致 |
|---|---|---|---|
| 简体中文 | 321 | 0 | 0 |
| 繁體中文 | 321 | 0 | 0 |
| English | 321 | 0 | 0 |
| 日本語 | 321 | 0 | 0 |
| 한국어 | 321 | 0 | 0 |
| Русский | 321 | 0 | 0 |
| Français | 321 | 0 | 0 |
| Deutsch | 321 | 0 | 0 |
| Español | 321 | 0 | 0 |
| 客家話（白話字羅馬字） | 321 | 0 | 0 |

25 条含 `${...}` 的模板键逐条模拟 `Tr.buildOne` 的正则转义与自匹配，全部可命中。

**3. 静态审计**

- APK 权限：CAMERA、USE_BIOMETRIC、VIBRATE、USE_FINGERPRINT，**无 INTERNET**
- `assets/gpl-3.0.txt`（35149 字节）已打包
- 全工程无 `runBlocking`、`Thread.sleep`、忙等 `while(true)`；唯一的循环是 `delay(1000 - now%1000)` 对齐整秒
- 文件 / asset / 相册 / 图标解码均在 `Dispatchers.IO` 或 `Dispatchers.Default`
- `apksigner verify` 通过

### 二、本轮修复的缺陷

1. **客家话 27 条模板条目整批失效**：键名多了一个转义反斜杠（`\${removed}` ≠ `${removed}`），查表落空后回退英文。已重写键名。
2. **占位符写法不一致**：日 / 韩 / 俄 / 法 / 德 / 西的「N 个分组」「N 秒」写成 `${it}` / `${seconds}`，源码是裸写法 `$it` / `$seconds`，填充取不到值。已统一。
3. **缺译补齐**：`取消`（6 种语言）、`返回` 与 `保存`（俄语）、`最低系统`（日语）。

### 三、无法自动验证（需真机）

相机实时扫码与相册识别、生物识别解锁、保险库落盘与锁定流程、加密备份导入导出、桌面图标呈现、手势返回与触控交互。云主机无 KVM，无法启动模拟器。

---

## English

**Result: all 48 OTP test vectors pass; the 10-language string tables are structurally complete. Three real defects were found and fixed in this pass.**

### 1. Automated tests (passed)

**OTP algorithms.** The project's own `otp/Base32.kt` and `otp/OtpGenerator.kt` were compiled and executed on the JVM against the standard vectors:

- RFC 4226 Appendix D — HOTP counters 0–9, 10 cases
- RFC 6238 Appendix B — TOTP at 6 timestamps × SHA1 / SHA256 / SHA512, 18 cases
- RFC 4648 — Base32 encode/decode, 7 cases, including space, lowercase and `=` padding tolerance
- Variants — Steam (5 chars), Yandex (8), mOTP (6): length and alphabet checks
- Invalid characters must raise `IllegalArgumentException`

`48 passed, 0 failed`

**i18n table audit.** Every language was compared key-by-key against the source strings (Simplified Chinese text is the lookup key):

| Language | Keys | Missing | Placeholder mismatch |
|---|---|---|---|
| Simplified Chinese | 321 | 0 | 0 |
| Traditional Chinese | 321 | 0 | 0 |
| English | 321 | 0 | 0 |
| 日本語 | 321 | 0 | 0 |
| 한국어 | 321 | 0 | 0 |
| Русский | 321 | 0 | 0 |
| Français | 321 | 0 | 0 |
| Deutsch | 321 | 0 | 0 |
| Español | 321 | 0 | 0 |
| 客家話 (Pha̍k-fa-sṳ romanization) | 321 | 0 | 0 |

All 25 templated keys containing `${...}` were replayed through the same regex escaping `Tr.buildOne` uses, and all self-match.

**Static audit.**

- APK permissions: CAMERA, USE_BIOMETRIC, VIBRATE, USE_FINGERPRINT — **no INTERNET**
- `assets/gpl-3.0.txt` (35,149 bytes) is packaged
- No `runBlocking`, `Thread.sleep` or busy `while(true)` anywhere; the only loop is `delay(1000 - now%1000)` to align to the next second
- All file, asset, gallery and icon decoding runs on `Dispatchers.IO` or `Dispatchers.Default`
- `apksigner verify` passes

### 2. Defects fixed

1. **27 Hakka templated entries never resolved**: their keys carried an extra escaped backslash (`\${removed}` instead of `${removed}`), so lookup missed and the UI fell back to English. Keys rewritten.
2. **Placeholder spelling mismatch**: Japanese, Korean, Russian, French, German and Spanish rendered “N groups” / “N seconds” as `${it}` / `${seconds}`, while the source uses the bare `$it` / `$seconds`, so the value never got substituted. Normalized.
3. **Missing translations**: `取消` in six languages, `返回` and `保存` in Russian, `最低系统` in Japanese.

### 3. Not automatically verifiable (needs a device)

Live camera scanning and gallery decoding, biometric unlock, vault persistence and locking, encrypted backup import/export, launcher icon rendering, gesture navigation and touch interactions. The build host has no KVM, so no emulator could be started.
