#!/usr/bin/env bash
# Bump the app version for each new change.
# Usage:
#   ./bump-version.sh          bump patch: 1.0.6 -> 1.0.7
#   ./bump-version.sh 1.1.0    set version name; versionCode always goes up by 1
set -euo pipefail

GRADLE="app/build.gradle.kts"

if [ ! -f "$GRADLE" ]; then
    echo "Error: $GRADLE not found. Run this script from the project root." >&2
    exit 1
fi

current_name=$(sed -n 's/^[[:space:]]*versionName = "\(.*\)"/\1/p' "$GRADLE" | head -n 1)
current_code=$(sed -n 's/^[[:space:]]*versionCode = \([0-9][0-9]*\)/\1/p' "$GRADLE" | head -n 1)

if [ -z "$current_name" ] || [ -z "$current_code" ]; then
    echo "Error: versionName or versionCode not found in $GRADLE" >&2
    exit 1
fi

new_name="${1:-}"
if [ -z "$new_name" ]; then
    IFS=. read -r major minor patch <<< "$current_name"
    new_name="$major.$minor.$((patch + 1))"
fi

if ! [[ "$new_name" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
    echo "Error: version must look like 1.2.3 (got '$new_name')" >&2
    exit 1
fi

if [ "$new_name" = "$current_name" ]; then
    echo "Error: version is already $new_name" >&2
    exit 1
fi

new_code=$((current_code + 1))

sed -i -E "s/^([[:space:]]*versionCode = )[0-9]+/\1$new_code/" "$GRADLE"
sed -i -E "s/^([[:space:]]*versionName = \")[^\"]+\"/\1$new_name\"/" "$GRADLE"

# Keep README version mentions in sync when present.
if [ -f README.md ]; then
    sed -i -E \
        -e "s/\`v$current_name\`/\`v$new_name\`/g" \
        -e "s/\`versionCode = $current_code\`/\`versionCode = $new_code\`/g" \
        -e "s/mycash-ussd-$current_name\.apk/mycash-ussd-$new_name.apk/g" \
        README.md
fi

echo "Version bumped: v$current_name (code $current_code) -> v$new_name (code $new_code)"
