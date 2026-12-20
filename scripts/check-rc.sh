#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
python3 AccentResourcesCheck.py
src=app/src/main/java/com/nuvio/tv
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
kotlinc StartupChecks.kt "$src"/core/profile/StartupChoice.kt "$src"/core/logging/LogDiagnostics.kt "$src"/ui/components/RemainingTime.kt "$src"/EclipseReleasePolicy.kt "$src"/ui/screens/collection/CollectionLayout.kt CollectionLayoutChecks.kt "$src"/updater/{ReleaseValidation,VersionUtils,UpdateChannel,UpdateBannerPolicy}.kt "$src"/ui/screens/collection/{CarouselWindow,CollectionArt}.kt "$src"/ui/screens/home/{ArtworkCandidates,CinemaRules}.kt {Carousel,Release,CollectionArt,Quick,Performance,Preview14}Checks.kt -d "$tmp"
for test in core.profile.Startup ui.screens.collection.CollectionLayout updater.Release ui.screens.collection.Carousel ui.screens.collection.CollectionArt ui.screens.home.Quick ui.screens.home.Performance ui.screens.home.Preview14; do
  kotlin -cp "$tmp" "com.nuvio.tv.${test}ChecksKt"
done
