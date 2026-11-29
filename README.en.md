# Verifier

[中文 README](README.md) · [Test Report / 测试报告](docs/TEST-REPORT.md) · [Changelog](CHANGELOG.md)

A native Android two-factor authenticator (2FA / OTP) built with Kotlin and Jetpack Compose. Feature set tracks Aegis and Stratum (formerly Authenticator Pro), and the app is **fully offline**: it does not request the `INTERNET` permission, secrets live only in a locally encrypted vault, and nothing is ever uploaded.

[中文说明](README.md)

## Features

- **Algorithms**: TOTP (RFC 6238), HOTP (RFC 4226, manual or auto-increment on copy), Steam Guard, Yandex.Key, mOTP / Mobile-OTP; SHA1 / SHA256 / SHA512 / MD5; 4–10 digits; 1–3600 s period
- **Vault**: whole-file AES-256-GCM, key derived with PBKDF2-HMAC-SHA512 (iteration count stored in the file header so old vaults keep opening); optional biometric unlock backed by an Android Keystore hardware key
- **Privacy**: FLAG_SECURE (screenshots, screen recording, recents preview), codes hidden by default, clipboard auto-clear, auto-lock on leaving the app or screen-off
- **Add accounts**: camera scan (CameraX + ZXing, torch), QR from gallery, manual Base32 entry with random generator, bulk `otpauth://` paste, Google Authenticator migration payloads, Aegis / generic CSV import, share intents
- **Organise**: groups, tags, favourites, search, three list layouts, four sort modes, multi-select batch actions, custom per-entry icons stored inside the encrypted vault
- **Ten languages**: 简体中文, 繁體中文, 客家话, English, 日本語, 한국어, Русский, Français, Deutsch, Español. The UI follows the system locale by default and can be overridden per app
- **Device info screen**: Build fields, `/proc/cpuinfo`, clocks, memory, storage, display and refresh rate, battery, cameras, sensors, root / SELinux traces, GLES — all read locally, no network access
- **Backup**: encrypted export with its own password, plain JSON with an explicit warning, Aegis-compatible JSON, import of Verifier / Aegis (plain and scrypt + AES-GCM) / otpauth text / CSV, merge-or-replace import, per-entry 2048×2048 QR PNG cached on disk

## Build

Requires JDK 17, Android SDK platform 35, build-tools 35.0.0.

```bash
./gradlew assembleDebug     # app/build/outputs/apk/debug/app-debug.apk
./gradlew bundleRelease     # app/build/outputs/bundle/release/app-release.aab
```

## Signing

Create your own keystore and copy `keystore.properties.example` to `keystore.properties` (ignored by git). Release builds are never signed with the debug certificate — if `keystore.properties` is absent, the release target simply stays unsigned.

## Layout

```
app/src/main/kotlin/com/totp/project/
├── otp/        algorithms, URI parsing, Aegis interop, QR export, CSV import
├── data/       encrypted vault store, import/export/merge policy
├── security/   crypto primitives, biometrics, settings persistence
├── scan/       CameraX preview + ZXing decoding
├── util/       clipboard, ActivityResult shim, icon tools
└── ui/         Compose screens, i18n, device info
```

## Licence

GPL-3.0 (see [LICENSE](LICENSE)). The "Verifier" name, app icon and the HWCFA mark remain the property of the original author and are **not** covered by the code licence — forks must rename and rebrand.
