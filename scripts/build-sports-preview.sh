#!/usr/bin/env bash
# Separate test app. Enable the pinned Live TV recovery service even when tracker IDs are absent.
set -euo pipefail
cd "$(dirname "$0")/.."
export CI_USE_DEBUG_SIGNING=true
bash ./gradlew -PeclipseUiPreview=true -PeclipseOfflinePreview=true -PeclipseUniversalOnly=true \
  -PeclipseWorker=https://eclipse-tmdb.jaymjmedia.workers.dev :app:assembleFullRelease "$@"
# A missing origin silently disables sign-in recovery even with a valid session.
grep -Fq 'ECLIPSE_WORKER = "https://eclipse-tmdb.jaymjmedia.workers.dev";' \
  app/build/generated/source/buildConfig/full/release/com/nuvio/tv/BuildConfig.java || {
    echo "Missing Eclipse account recovery service in the preview configuration." >&2
    exit 1
  }
