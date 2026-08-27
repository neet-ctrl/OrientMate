#!/usr/bin/env sh

# GitHub Actions provisions the pinned Gradle distribution before invoking this
# script. Keeping this launcher small also avoids committing a binary wrapper JAR
# to the source-only project.
set -eu

if ! command -v gradle >/dev/null 2>&1; then
  echo "Gradle is not available. Run this project through the GitHub Actions workflow." >&2
  exit 1
fi

exec gradle "$@"