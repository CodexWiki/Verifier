# 发布清单

仓库内的代码、协议、文档、CI 都已就位，只剩推到远端。以下步骤任选一条。

## 一、自己推（2 分钟）

```bash
cd Verifier
git remote add origin https://github.com/<你的用户名>/Verifier.git
git push -u origin main
git push origin --tags
```

推完在网页上新建 Release，tag 选 `v1.0.23`，附件挂：

- `Verifier-1.0.23-debug.apk`（debug 包名 `com.totp.project.debug`）
- `Verifier-1.0.23-source.tar.gz`（由 `git archive v1.0.23` 导出）

## 二、用脚本推

```bash
./scripts/push_github.sh <用户名> <仓库名> <PAT>
```

脚本会建远端、推 `main`、推所有 tag。PAT 需要 `repo` 权限，别写进任何文件。

## 三、发布检查项

- [ ] `LICENSE` 为 GPL-3.0 全文，README 顶部写明许可
- [ ] 仓库内无 `keystore.properties` / `*.jks` / `*.apk`（`.gitignore` 已挡）
- [ ] `docs/fdroid.md` 的 versionName / commit 与 tag 一致
- [ ] CI 在 `main` 上跑通（`.github/workflows/android.yml`）
- [ ] Release 说明里写清：无网络权限、密钥仅本机、忘记主密码不可找回

## 四、F-Droid 收录（可选）

1. Fork `fdroid/fdroiddata`，新建 `metadata/com.totp.project.yml`。
2. 内容参照 `docs/fdroid.md`，`Builds` 里填 `versionName: '1.0.23'`、`commit: v1.0.23`、`subdir: app`。
3. F-Droid 用自己的密钥重签名，用户需卸载本地 debug 包再装。
