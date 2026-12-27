#!/usr/bin/env bash
# Run from a clean, up-to-date dev/0.5.0 checkout. No force pushes or branch switches.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
target=dev/0.5.0
if [[ "$(git branch --show-current)" != "$target" || -n "$(git status --porcelain)" ]] ||
    git rev-parse -q --verify MERGE_HEAD >/dev/null; then
    echo "请先在干净的 $target 分支运行。" >&2
    exit 1
fi
fetch_refs() {
    git fetch --no-tags origin main:refs/remotes/origin/main "$target:refs/remotes/origin/$target"
}
fetch_refs
if [[ "$(git rev-parse HEAD)" != "$(git rev-parse "origin/$target")" ]]; then
    echo "本地与远端 $target 不一致，请先核对 git log --left-right HEAD...origin/$target。" >&2
    exit 1
fi
if git merge-base --is-ancestor origin/main HEAD; then
    echo "$target 已包含 origin/main。"
    exit 0
fi
git merge --no-ff --no-commit origin/main
python3 .github/scripts/check-wiki-links.py
./gradlew build --no-daemon
node --test src/test/js/kepler.test.mjs
git diff --cached --check
git diff --exit-code
fetch_refs
if [[ "$(git rev-parse HEAD)" != "$(git rev-parse "origin/$target")" ||
      "$(git rev-parse MERGE_HEAD)" != "$(git rev-parse origin/main)" ]]; then
    echo "验证期间远端有新提交。请核对后用 git merge --abort 取消本次合并，更新分支再重试。" >&2
    exit 1
fi
git commit -m "同步 main 到 $target"
git push origin "HEAD:refs/heads/$target"
