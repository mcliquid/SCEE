#!/bin/sh
# Live hook checks with a synthetic hooktest remote (run from repo root).
set -e
root=$(git rev-parse --show-toplevel)
cd "$root"
zero=0000000000000000000000000000000000000000
remote_name=hooktest
trap 'git update-ref -d refs/remotes/hooktest/SCEE-mc >/dev/null 2>&1 || true' EXIT INT HUP TERM

echo "== githooks/self-test.sh =="
sh githooks/self-test.sh

echo "== commit-msg rejects 99b09bb-style message =="
bad_msg=$(mktemp)
printf '%s\n' 'Merge StreetComplete #7445: osmfeatures 9 and NSI shard format' >"$bad_msg"
if sh githooks/commit-msg "$bad_msg"; then
	echo "FAIL: commit-msg should reject 99b09bb text" >&2
	exit 1
fi
good_msg=$(mktemp)
printf '%s\n' 'Update from upstream' >"$good_msg"
sh githooks/commit-msg "$good_msg"

echo "== simulate published history on hooktest remote =="
publish_base=$(git rev-parse origin/SCEE-mc 2>/dev/null || git rev-parse upstream-publish@{u} 2>/dev/null || git rev-parse SCEE-mc)
git update-ref "refs/remotes/${remote_name}/SCEE-mc" "$publish_base"

echo "== pre-push allows first push of new branch at already-published tip =="
if printf '%s %s %s %s\n' refs/heads/publish-alias "$publish_base" refs/heads/publish-alias "$zero" |
	sh githooks/pre-push "$remote_name" "hooktest-synthetic"; then
	:
else
	echo "FAIL: first push of new branch at published tip should pass" >&2
	exit 1
fi

echo "== pre-push blocks newly publishable forbidden commit =="
tree=$(git rev-parse "$publish_base"^{tree})
parent=$(git rev-parse "$publish_base")
forbidden=$(printf '%s' 'Fork-only bad StreetComplete mention' | git commit-tree "$tree" -p "$parent")
if printf '%s %s %s %s\n' refs/heads/hook-forbidden-test "$forbidden" refs/heads/hook-forbidden-test "$parent" |
	sh githooks/pre-push "$remote_name" "hooktest-synthetic"; then
	echo "FAIL: pre-push should block forbidden new commit" >&2
	exit 1
fi

echo "== pre-push blocks integration branch (upstream SHA newly published) =="
integration_tip=$(git rev-parse upstream-integration)
if printf '%s %s %s %s\n' refs/heads/SCEE-mc "$integration_tip" refs/heads/SCEE-mc "$publish_base" |
	sh githooks/pre-push "$remote_name" "hooktest-synthetic"; then
	echo "FAIL: push of upstream-integration must be blocked" >&2
	exit 1
fi

echo "== pre-push allows squash publication branch =="
pub_tip=$(git rev-parse upstream-publish 2>/dev/null || git rev-parse HEAD)
if [ "$pub_tip" != "$publish_base" ]; then
	if printf '%s %s %s %s\n' refs/heads/SCEE-mc "$pub_tip" refs/heads/SCEE-mc "$publish_base" |
		sh githooks/pre-push "$remote_name" "hooktest-synthetic"; then
		:
	else
		echo "FAIL: squash publication push should pass" >&2
		exit 1
	fi
else
	echo "SKIP: upstream-publish not ahead of publish base yet" >&2
fi

echo "githooks validate-hooks-live: OK"