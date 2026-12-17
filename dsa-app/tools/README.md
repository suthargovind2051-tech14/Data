# Video tools for AlgoDojo lessons

Free tools for making video lessons from the app's animations. They run on a computer or CI,
not inside the phone app.

| Tool | Use here |
|---|---|
| **Hyperframes** | Turns an HTML + GSAP animation into an MP4. Example: `video/bubble-sort` (vertical, for Shorts/Reels). `cd video/bubble-sort && npm run check && npm run render` |
| **FFmpeg** | Cut, join, convert, extract audio, burn in captions. |
| **yt-dlp** | `tools/download.sh <url> [audio]`. Only for content you made or may use. |
| **Whisper** | Speech to text and captions. Original (openai/whisper) CLI: `whisper lesson.mp3 --model small --language en`. Script version (faster): `python3 tools/transcribe.py lesson.mp4` writes `.txt`, `.srt`, `.vtt`. |

Install everything: `bash tools/setup.sh`.
