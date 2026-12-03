#!/bin/sh
# Builds Apple/Assets.xcassets from the realistic bud renders used by the desktop client.
# Usage: Apple/Tools/make-assets.sh   (run from anywhere)
set -e
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
SRC="$ROOT/GalaxyBudsClient/Resources/Device/Realistic"
DST="$ROOT/Apple/Assets.xcassets"
rm -rf "$DST"; mkdir -p "$DST"
echo '{"info":{"author":"xcode","version":1}}' > "$DST/Contents.json"
for f in "$SRC"/*-0.png; do
  base="$(basename "$f" -0.png)"
  for pair in "0:left" "1:right"; do
    idx="${pair%%:*}"; side="${pair##*:}"
    set_dir="$DST/$base-$side.imageset"; mkdir -p "$set_dir"
    cp "$SRC/$base-$idx.png" "$set_dir/$base-$side.png"
    printf '{"images":[{"filename":"%s","idiom":"universal"}],"info":{"author":"xcode","version":1}}\n' "$base-$side.png" > "$set_dir/Contents.json"
  done
done
echo "Generated $(ls "$DST" | grep -c imageset) image sets"
