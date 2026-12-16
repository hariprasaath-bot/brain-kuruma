#!/usr/bin/env bash
# Creates the local "GitLab" for the demo: a bare git remote with the sample service on main.
# Agents clone from and push to it exactly as they would with a real GitLab URL.
# Re-running it resets the remote (all feature branches are removed).
set -euo pipefail
HOME_DIR="$(cd "$(dirname "$0")/.." && pwd)"
SRC="$HOME_DIR/samples/demo-orders-service"
REMOTE="$HOME_DIR/samples/remotes/demo-orders-service.git"
TMP="$(mktemp -d)"

rm -rf "$REMOTE"
mkdir -p "$(dirname "$REMOTE")"
# Plain init + symbolic-ref instead of --initial-branch, which needs git 2.28+.
git init --quiet --bare "$REMOTE"
git --git-dir="$REMOTE" symbolic-ref HEAD refs/heads/main

git clone --quiet "$REMOTE" "$TMP/repo"
(cd "$SRC" && tar --exclude=target -cf - .) | (cd "$TMP/repo" && tar -xf -)
cd "$TMP/repo"
git symbolic-ref HEAD refs/heads/main
git add -A
git -c user.name="AIDLC Demo" -c user.email="aidlc-demo@example.local" commit --quiet -m "Initial orders service"
git push --quiet origin main
rm -rf "$TMP"
echo "Sample remote ready: $REMOTE (branch main)"
