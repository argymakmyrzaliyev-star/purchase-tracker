#!/usr/bin/env bash
set -euo pipefail
umask 077
dir="$HOME/.config/purchase-tracker"
mkdir -p "$dir"
chmod 700 "$dir"
file="$dir/aws-demo.env"
if [[ -e "$file" ]]; then
  printf 'Existing credentials preserved: %s\n' "$file"
  exit 0
fi
tmp="$(mktemp "$dir/.aws-demo.XXXXXXXX")"
trap 'rm -f "$tmp"' EXIT
{
  printf 'CSS_DB_PASSWORD=%s\n' "$(openssl rand -hex 32)"
  printf 'CSS_JWT_SECRET=%s\n' "$(openssl rand -hex 48)"
  printf 'CSS_REQUESTER_PASSWORD=%s\n' "$(openssl rand -hex 16)"
  printf 'CSS_APPROVER_PASSWORD=%s\n' "$(openssl rand -hex 16)"
} > "$tmp"
# No replacement of a previously created database password.
ln "$tmp" "$file"
printf 'Created mode-0600 credentials outside repository: %s\n' "$file"
