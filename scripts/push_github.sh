#!/usr/bin/env bash
# 用法: ./scripts/push_github.sh <用户名> <仓库名> <PAT>
set -euo pipefail

USER_NAME="${1:?缺少用户名}"
REPO="${2:-Verifier}"
TOKEN="${3:?缺少 PAT（需 repo 权限，勿写入任何文件）}"

cd "$(dirname "$0")/.."

if git remote | grep -qx origin; then
  git remote set-url origin "https://${USER_NAME}:${TOKEN}@github.com/${USER_NAME}/${REPO}.git"
else
  git remote add origin "https://${USER_NAME}:${TOKEN}@github.com/${USER_NAME}/${REPO}.git"
fi

git push -u origin main
git push origin --tags

# 推完把远端地址去掉 token，避免留在 .git/config 里
git remote set-url origin "https://github.com/${USER_NAME}/${REPO}.git"
echo "已推送 main 与 tag，远端: https://github.com/${USER_NAME}/${REPO}"
