#!/bin/bash
# The films for the description of a release, made from the frames of
# RELEASE_FILM=1 ./gradlew testDebugUnitTest --tests '*ReadmeScreenshots.film*'
# Usage: tools/release_gifs.sh 1.6.0
set -euo pipefail
cd "$(dirname "$0")/.."
version=${1:?version}
frames=app/build/outputs/roborazzi/release
mkdir -p docs/releases/media
# The screens of the new look flow into each other: 0.5 s still, 0.3 s of change, round and round.
python3 - "$frames/interface" <<'PY'
import glob, os, sys
from PIL import Image
d = sys.argv[1]
stills = [Image.open(f).convert("RGB") for f in sorted(glob.glob(d + "/[0-9]*.png"))]
out = d + "-flow"
os.makedirs(out, exist_ok=True)
for f in glob.glob(out + "/*.png"): os.remove(f)
n = 0
for i, a in enumerate(stills):
    b = stills[(i + 1) % len(stills)]
    for k in range(13):
        t = max(0.0, (k - 7) / 6)
        t = t * t * (3 - 2 * t)
        (a if t == 0 else Image.blend(a, b, t)).save(f"{out}/{n:04d}.png")
        n += 1
PY
for name in interface-flow connect record-start record-on record-send history profiles check; do
  # 12.5 frames a second is 8 hundredths of a second each, a whole number, as GIF needs.
  # Floyd-Steinberg: with an ordered dither the glow falls into rings.
  ffmpeg -v error -y -framerate 50/3 -i "$frames/$name/%04d.png" \
    -vf "fps=12.5,scale=280:-1:flags=lanczos,split[a][b];[a]palettegen=stats_mode=full[p];[b][p]paletteuse=dither=floyd_steinberg:diff_mode=rectangle" \
    -loop 0 "docs/releases/media/$version-${name%-flow}.gif" &
done
wait
ls -l docs/releases/media/"$version"-*.gif
