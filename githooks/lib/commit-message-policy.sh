# Shared SCEE-mc commit message policy (sourced by githooks).
# Shell: POSIX sh (Git for Windows / Git Bash).

print_commit_message_policy_violation() {
	cat <<'EOF' >&2
SCEE-mc: Commit-Nachricht verweist auf StreetComplete oder enthält Issue-#-Nummern.

Eigene Commits, Merge-Nachrichten und Push-Inhalte beschreiben den Inhalt neutral
(z. B. "Merge upstream NSI preset changes") — ohne StreetComplete, ohne
streetcomplete/StreetComplete-URLs und ohne nackte #Nummern.

Unverändert übernommene Upstream-Commits dürfen per Push nicht erstmals auf
dem Zielremote erscheinen (Squash-Veröffentlichung). Bereits dort veröffentlichte
Historie bleibt zulässig.
EOF
}

print_upstream_sha_publish_violation() {
	cat <<'EOF' >&2
SCEE-mc: Push würde Original-Upstream-Commits erstmals auf dem Zielremote veröffentlichen.

Upstream-Abgleiche nur lokal auf upstream-integration; Veröffentlichung per Squash
vom aktuellen origin/SCEE-mc. Keine neuen Original-Upstream-SHAs auf GitHub.
EOF
}

# Reads message from file (commit-msg hook) or stdin when file is "-".
commit_message_from_args() {
	if [ "$1" = "-" ]; then
		cat
	else
		cat "$1"
	fi
}

# Exit 0 = allowed, 1 = policy violation.
check_commit_message_text() {
	msg="$1"
	# Repo / URL references
	echo "$msg" | grep -qiE 'streetcomplete/streetcomplete' && return 1
	echo "$msg" | grep -qiE 'github\.com/streetcomplete/' && return 1
	# Name + issue, or bare issue numbers (own messages only; upstream exempt on push)
	echo "$msg" | grep -qiE 'streetcomplete[[:space:]]*#[0-9]+' && return 1
	echo "$msg" | grep -qE '#[0-9]+' && return 1
	# Verweis auf StreetComplete (Wortlaut)
	echo "$msg" | grep -qi 'StreetComplete' && return 1
	return 0
}

check_commit_message_file() {
	msg=$(commit_message_from_args "$1")
	check_commit_message_text "$msg"
}

# True when this commit object is part of published upstream history (unchanged adoption).
is_unchanged_upstream_commit() {
	sha="$1"
	ref=""
	for ref in streetcomplete/master upstream/master; do
		if git rev-parse --verify "$ref" >/dev/null 2>&1 </dev/null; then
			if git merge-base --is-ancestor "$sha" "$ref" 2>/dev/null </dev/null; then
				return 0
			fi
		fi
	done
	return 1
}

# True when commit is already reachable from a ref on the push remote (already published).
is_already_published_on_push_remote() {
	sha="$1"
	remote_name=$2
	[ -n "$remote_name" ] || return 1
	for tip in $(git for-each-ref "refs/remotes/${remote_name}" --format='%(objectname)' 2>/dev/null </dev/null); do
		if git merge-base --is-ancestor "$sha" "$tip" 2>/dev/null </dev/null; then
			return 0
		fi
	done
	return 1
}