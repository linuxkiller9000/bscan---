#!/bin/sh
# Runs the real detector over real page photos and writes what it found for each.
# Usage: tools/gutter-harness.sh PHOTO_DIR [REPORT]
set -e
dir=${1:?photo directory}
report=${2:-/tmp/gutter-report.txt}
raw=/tmp/gutter
mkdir -p "$raw"
python3 - "$dir" "$raw" <<'PY'
import sys, os, numpy as np
from PIL import Image
src, out = sys.argv[1], sys.argv[2]
for name in sorted(os.listdir(src)):
    if not name.lower().endswith(('.jpg', '.jpeg', '.png')):
        continue
    im = Image.open(os.path.join(src, name)).convert('L')
    w0, h0 = im.size
    if w0 > 1000:
        im = im.resize((1000, int(h0 * 1000 / w0)), Image.LANCZOS)
    a = np.asarray(im, dtype=np.uint8)
    h, w = a.shape
    with open(os.path.join(out, os.path.splitext(name)[0] + '.gray'), 'wb') as f:
        f.write(w.to_bytes(4, 'little')); f.write(h.to_bytes(4, 'little')); f.write(a.tobytes())
    print('prepared', name, w, h)
PY
cd "$(dirname "$0")/.."
./gradlew :app:testDebugUnitTest --offline --console=plain \
  -Dorg.gradle.jvmargs=-Xmx1280m \
  --tests 'com.bscan.app.processing.GutterHarnessTest' \
  -Dgutter.dir="$raw" -Dgutter.report="$report"
cat "$report"
