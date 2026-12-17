#!/usr/bin/env bash
# Creates the local "GitLab" for the demo: one bare git remote per sample project
# (samples/<name> -> samples/remotes/<name>.git), each with the project on main.
# Agents clone from and push to them exactly as they would with real GitLab URLs.
# Re-running it resets the remotes (all feature branches are removed).
set -euo pipefail
HOME_DIR="$(cd "$(dirname "$0")/.." && pwd)"

for SRC in "$HOME_DIR"/samples/*/; do
  SRC="${SRC%/}"
  NAME="$(basename "$SRC")"
  [ "$NAME" = remotes ] && continue
  [ -f "$SRC/pom.xml" ] || [ -f "$SRC/package.json" ] || continue
  REMOTE="$HOME_DIR/samples/remotes/$NAME.git"
  TMP="$(mktemp -d)"

  rm -rf "$REMOTE"
  mkdir -p "$(dirname "$REMOTE")"
  # Plain init + symbolic-ref instead of --initial-branch, which needs git 2.28+.
  git init --quiet --bare "$REMOTE"
  git --git-dir="$REMOTE" symbolic-ref HEAD refs/heads/main

  git clone --quiet "$REMOTE" "$TMP/repo"
  (cd "$SRC" && tar --exclude=target --exclude=node_modules -cf - .) | (cd "$TMP/repo" && tar -xf -)
  (
    cd "$TMP/repo"
    git symbolic-ref HEAD refs/heads/main
    git add -A
    git -c user.name="AIDLC Demo" -c user.email="aidlc-demo@example.local" commit --quiet -m "Initial $NAME"
    git push --quiet origin main
  )
  rm -rf "$TMP"
  echo "Sample remote ready: $REMOTE (branch main)"
done
