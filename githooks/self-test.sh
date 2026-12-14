#!/bin/sh
# Quick policy checks (run from repo root: sh githooks/self-test.sh).

set -e
root=$(git rev-parse --show-toplevel)
cd "$root"
. "$root/githooks/lib/commit-message-policy.sh"

reject() {
	msg=$1
	if check_commit_message_text "$msg"; then
		echo "FAIL: should reject: $msg" >&2
		exit 1
	fi
}

accept() {
	msg=$1
	if ! check_commit_message_text "$msg"; then
		echo "FAIL: should accept: $msg" >&2
		exit 1
	fi
}

# 99b09bb (fork merge — must be rejected for new commits / push)
reject 'Merge StreetComplete #7445: osmfeatures 9 and NSI shard format

Integrate upstream NSI v8+ pipeline with official osmfeatures 9.0.0 from
Maven Central while keeping SCEE-mc desktop metadata packaging and fork
build settings.'

accept 'Merge upstream NSI preset changes'

accept 'Integrate osmfeatures 9 and NSI shard format from upstream'

# Upstream-style subject (exempt on push via ancestry, but still “bad” text)
if ! check_commit_message_text 'Support NSI v8 onwards (#7445)'; then
	if is_unchanged_upstream_commit 2872f5c6a1971dafdbe7be31b9ea3ff1a0d74837 2>/dev/null; then
		:
	else
		echo "WARN: expected 2872f5c6a1 to be upstream ancestor (fetch streetcomplete?)" >&2
	fi
fi

if is_unchanged_upstream_commit 99b09bb02c670087bd58fc345ed6d43df2654196 2>/dev/null; then
	echo "FAIL: fork merge 99b09bb must not count as upstream" >&2
	exit 1
fi

parent=$(git rev-parse 99b09bb^1 </dev/null)
if printf '%s %s %s %s\n' refs/heads/t 99b09bb02c670087bd58fc345ed6d43df2654196 refs/heads/t "$parent" |
	sh githooks/pre-push origin >/dev/null 2>&1; then
	echo "FAIL: pre-push must reject 99b09bb in push range" >&2
	exit 1
fi

if git rev-parse --verify streetcomplete/master >/dev/null 2>&1 </dev/null; then
	up_sha=$(git rev-parse streetcomplete/master </dev/null)
	up_parent=$(git rev-parse streetcomplete/master^ </dev/null)
	if printf '%s %s %s %s\n' refs/heads/t "$up_sha" refs/heads/t "$up_parent" |
		sh githooks/pre-push origin >/dev/null 2>&1; then
		echo "FAIL: pre-push must block first-time upstream SHA publish" >&2
		exit 1
	fi
fi

echo "githooks self-test: OK"