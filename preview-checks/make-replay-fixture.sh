#!/usr/bin/env bash
# Local test signal for the live TV tests. Use the printed path as -Declipse.ts=...
set -eu
out=${1:-build/replay-fixture.ts}
mkdir -p "$(dirname "$out")"
ffmpeg -nostdin -loglevel error -f lavfi -i testsrc2=size=160x90:rate=10 \
  -f lavfi -i sine=frequency=430:sample_rate=32000 -t 96 \
  -c:v libx264 -g 10 -preset ultrafast -b:v 80k -c:a aac -b:a 36k -f mpegts "$out"
realpath "$out"
