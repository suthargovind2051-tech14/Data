#!/usr/bin/env bash
# Installs the free video tools used to make AlgoDojo lesson videos.
# Needs: python3 (3.9+), pip, node (18+), npm, git.
set -euo pipefail

echo "== ffmpeg =="
if command -v ffmpeg >/dev/null; then ffmpeg -version | head -1
else echo "Not found. Ubuntu/Debian: sudo apt-get install -y ffmpeg   macOS: brew install ffmpeg"; fi

echo "== yt-dlp =="
pip3 install -q -U yt-dlp && yt-dlp --version

echo "== openai-whisper (original, from GitHub) =="
pip3 install -q -U "git+https://github.com/openai/whisper.git"
echo "faster-whisper (quicker CPU version, used by transcribe.py)"
# av is pinned: faster-whisper 1.2.x does not work with av 17 or newer.
pip3 install -q -U faster-whisper "av>=14,<17"

echo "== hyperframes =="
npx --yes hyperframes@0.10.46 --help | head -1

echo "All set. See tools/README.md"
