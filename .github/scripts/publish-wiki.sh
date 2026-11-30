#!/usr/bin/env bash
set -euo pipefail

official_wiki=https://github.com/jxt159753/BlockSpaceProgram.wiki.git
wiki_remote=${1:-$official_wiki}
source_root=$(git -C "$(dirname "$0")" rev-parse --show-toplevel)
source_sha=$(git -C "$source_root" rev-parse HEAD)

temp_dir=$(mktemp -d)
trap 'rm -rf -- "$temp_dir"' EXIT
checkout="$temp_dir/wiki"

git clone "$wiki_remote" "$checkout"
git -C "$checkout" rm -rq --ignore-unmatch .
git -C "$source_root" archive "$source_sha" wiki/ | tar -x --strip-components=1 -C "$checkout"
git -C "$checkout" add --all
if git -C "$checkout" diff --cached --quiet; then
    echo "Wiki already matches $source_sha"
    exit 0
fi

git -C "$checkout" -c user.name='github-actions[bot]' \
    -c user.email='41898282+github-actions[bot]@users.noreply.github.com' \
    commit -m "同步 Wiki（$source_sha）"

if [[ -n ${GITHUB_TOKEN:-} && "$wiki_remote" == "$official_wiki" ]]; then
    # Keep the Actions credential out of the remote URL and scope it to the Wiki push.
    auth=$(printf 'x-access-token:%s' "$GITHUB_TOKEN" | base64 | tr -d '\n')
    GIT_CONFIG_COUNT=1 GIT_CONFIG_KEY_0="http.$official_wiki.extraheader" \
        GIT_CONFIG_VALUE_0="AUTHORIZATION: basic $auth" GIT_TERMINAL_PROMPT=0 \
        git -C "$checkout" push origin HEAD
else
    git -C "$checkout" push origin HEAD
fi
