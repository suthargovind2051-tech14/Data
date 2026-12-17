#!/usr/bin/env python3
"""Speech to text with Whisper (faster-whisper). Writes .txt, .srt and .vtt.

  python3 tools/transcribe.py lesson.mp4
  python3 tools/transcribe.py lesson.mp3 --model base --language hi
Models: tiny, base, small, medium, large-v3. The model downloads on first use.
"""
import argparse
import pathlib

from faster_whisper import WhisperModel


def ts(sec, sep):
    ms = int(round(sec * 1000))
    h, ms = divmod(ms, 3600000)
    m, ms = divmod(ms, 60000)
    s, ms = divmod(ms, 1000)
    return f"{h:02}:{m:02}:{s:02}{sep}{ms:03}"


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("media")
    ap.add_argument("--model", default="small")
    ap.add_argument("--language", default=None, help="two-letter code such as en or hi; default: detect")
    ap.add_argument("--out", default=None, help="output folder (default: next to the input)")
    a = ap.parse_args()
    src = pathlib.Path(a.media)
    out = pathlib.Path(a.out) if a.out else src.parent
    out.mkdir(parents=True, exist_ok=True)
    segs, info = WhisperModel(a.model, device="cpu", compute_type="int8").transcribe(str(src), language=a.language, vad_filter=True)
    segs = list(segs)
    print(f"language: {info.language}, {len(segs)} segments")
    stem = out / src.stem
    stem.with_suffix(".txt").write_text("\n".join(s.text.strip() for s in segs) + "\n", encoding="utf-8")
    stem.with_suffix(".srt").write_text("".join(f"{i}\n{ts(s.start, ',')} --> {ts(s.end, ',')}\n{s.text.strip()}\n\n" for i, s in enumerate(segs, 1)), encoding="utf-8")
    stem.with_suffix(".vtt").write_text("WEBVTT\n\n" + "".join(f"{ts(s.start, '.')} --> {ts(s.end, '.')}\n{s.text.strip()}\n\n" for s in segs), encoding="utf-8")


if __name__ == "__main__":
    main()
