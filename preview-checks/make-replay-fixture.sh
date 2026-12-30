#!/usr/bin/env bash
# Local test signal for the live TV tests. Use the printed path as -Declipse.ts=...
set -eu
out=${1:-build/replay-fixture.ts}
# LiveStall32Test needs 30 minutes: pass 1800 as the second argument and use the path as -Declipse.longTs=...
seconds=${2:-96}
mkdir -p "$(dirname "$out")"
ffmpeg -nostdin -loglevel error -f lavfi -i testsrc2=size=160x90:rate=10 \
  -f lavfi -i sine=frequency=430:sample_rate=32000 -t "$seconds" \
  -pix_fmt yuv420p -c:v libx264 -profile:v high -g 10 -keyint_min 10 -sc_threshold 0 -b:v 80k -c:a aac -b:a 36k -f mpegts "$out"
realpath "$out"
