#!/usr/bin/env bash
# yt-dlp helper.  tools/download.sh <url>  (video)   |   tools/download.sh <url> audio  (mp3)
# Only download content you made or have permission to use.
set -euo pipefail
url="${1:?usage: download.sh <url> [audio]}"
dir="$(dirname "$0")/downloads"; mkdir -p "$dir"
if [ "${2:-}" = "audio" ]; then
  yt-dlp -x --audio-format mp3 -o "$dir/%(title).80s.%(ext)s" "$url"
else
  yt-dlp -f "bv*[ext=mp4]+ba[ext=m4a]/b[ext=mp4]/b" --merge-output-format mp4 -o "$dir/%(title).80s.%(ext)s" "$url"
fi
