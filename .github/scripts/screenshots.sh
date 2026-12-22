#!/usr/bin/env bash
# Shrinks the screenshots taken by the instrumentation tests, builds one contact
# sheet, and publishes them as git blobs (see publish-blob.sh).
set -euo pipefail

source_dir=app/build/outputs/connected_android_test_additional_output
out=screenshots
mkdir -p "$out"
[ -d "$source_dir" ] || exit 0
find "$source_dir" -name 'device-info*.txt' -exec cat {} \; | while read -r line; do
  echo "::notice title=device::$line"
done
find "$source_dir" -name '*.png' -exec cp {} "$out/" \;
ls "$out"/*.png >/dev/null 2>&1 || exit 0
mogrify -format jpg -quality 80 -resize 50% "$out"/*.png
montage -label '%t' -tile 6x -geometry 270x600+8+8 -pointsize 16 "$out"/*.jpg "$out/sheet-api$1.jpg" || true
.github/scripts/publish-blob.sh "$out"/*.jpg
