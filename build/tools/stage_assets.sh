#!/usr/bin/env bash
# Stage patched language_server, glibc runtime, web UI, bus, plugins, and env into app/staged-assets
# so Gradle assembleRelease packages the exact runtime payload cleanly.
set -euo pipefail

export LANG=C.UTF-8
export LC_ALL=C.UTF-8

PROJECT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
export PROJECT

. "$PROJECT/build/lib/log.sh"
. "$PROJECT/build/lib/flags.sh"
parse_args "$@"
. "$PROJECT/build/lib/paths.sh"
setup_paths

rm -rf "$BUILD_DIR/staging" "$BUILD_DIR/apk" "$BUILD_DIR/gen" "$PROJECT/app/staged-assets"
mkdir -p "$BUILD_DIR/staging" "$STAGE_ASSETS" "$PROJECT/app/staged-assets"

for phase in \
    01-stage-core.sh \
    02-patch.sh \
    03-glibc-libs.sh \
    04-runtime.sh \
    04b-ldcheck.sh \
    04c-rt-manifest.sh \
    05-web-bus.sh \
    05b-env.sh; do
    . "$PHASES_DIR/$phase"
done

rm -rf "$PROJECT/app/staged-assets"
mv "$STAGE_ASSETS" "$PROJECT/app/staged-assets"
log "Staged Gradle assets ready at $PROJECT/app/staged-assets"
du -sh "$PROJECT/app/staged-assets"/*
