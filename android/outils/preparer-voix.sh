#!/bin/bash
# Télécharge le moteur de voix et les deux modèles français, puis les range dans l'app. À lancer une fois avant de compiler.
# Ces fichiers sont trop gros pour git. Il faut curl, unzip et python3 avec « pip install onnx numpy ».
set -euo pipefail
cd "$(dirname "$0")/.."
HF=https://huggingface.co/csukuangfj
T="$(mktemp -d)"; trap 'rm -rf "$T"' EXIT
A=app/src/main/assets/voix; mkdir -p "$A" app/libs
verifier() { echo "$2  $1" | sha256sum -c --quiet -; }

curl -fsSL -o app/libs/sherpa-onnx.aar "$HF/sherpa-onnx-libs/resolve/main/android/aar/sherpa-onnx-1.12.9.aar"
verifier app/libs/sherpa-onnx.aar 08b1e34d196cfaf6d8af600f559179248684d2589665e3855a885fdacd49bd89
for v in siwis upmc; do
  R="$HF/vits-piper-fr_FR-$v-medium/resolve/main"
  curl -fsSL -o "$T/$v.onnx" "$R/fr_FR-$v-medium.onnx"
  curl -fsSL -o "$A/$v.tokens" "$R/tokens.txt"
  python3 outils/demi-precision.py "$T/$v.onnx" "$A/$v.onnx"
done
# Prononciation : seules les données utiles au français et à l'anglais.
D="$A/espeak-ng-data"; mkdir -p "$D/lang/roa" "$D/lang/gmw" "$D/voices"
R="$HF/vits-piper-fr_FR-siwis-medium/resolve/main/espeak-ng-data"
for f in phontab phonindex phondata phondata-manifest intonations fr_dict en_dict lang/roa/fr lang/gmw/en; do curl -fsSL -o "$D/$f" "$R/$f"; done
( cd "$D" && find . -type f | sed 's|^\./||' | sort ) > "$A/liste.txt"
du -sh "$A"
