"""Final tags, written with mutagen after yt-dlp (design F3: no FFmpegMetadata, no YouTube genre)."""
from pathlib import Path

from mutagen import File
from mutagen.mp4 import MP4, MP4FreeForm
from mutagen.oggopus import OggOpus

from station.naming import Track

MP4_YT_ID = "----:com.apple.iTunes:YT_ID"


def write_tags(path: Path, t: Track) -> None:
    """Tags Spindle reads (TrackRules.kt). Leaves the embedded cover alone; drops any genre."""
    if path.suffix == ".opus":
        f = OggOpus(path)
        f.pop("GENRE", None)
        fields = {"TITLE": t.title, "ARTIST": t.artist, "ALBUMARTIST": t.albumartist, "ALBUM": t.album,
                  "TRACKNUMBER": t.track, "DATE": t.year, "YT_ID": t.yt_id}
        for key, value in fields.items():
            if value is None:
                f.pop(key, None)
            else:
                f[key] = [str(value)]
    elif path.suffix == ".m4a":
        f = MP4(path)
        for key in ("\xa9gen", "gnre"):
            f.pop(key, None)
        f.update({"\xa9nam": [t.title], "\xa9ART": [t.artist], "aART": [t.albumartist], "\xa9alb": [t.album],
                  MP4_YT_ID: [MP4FreeForm(t.yt_id.encode())]})
        for key, value in (("trkn", [(t.track, 0)] if t.track else None), ("\xa9day", [str(t.year)] if t.year else None)):
            if value is None:
                f.pop(key, None)
            else:
                f[key] = value
    else:
        raise ValueError(f"formato no soportado: {path.suffix}")
    f.save()


def read_yt_id(path: Path) -> str | None:
    """The YouTube id Station wrote, in any format mutagen reads; None when absent."""
    f = File(path)
    if f is None or f.tags is None:
        return None
    for key in ("YT_ID", "yt_id", MP4_YT_ID, "TXXX:YT_ID"):
        if key in f.tags:
            value = f.tags[key]
            value = value[0] if isinstance(value, list) else value.text[0]
            return bytes(value).decode() if isinstance(value, MP4FreeForm) else str(value)
    return None
