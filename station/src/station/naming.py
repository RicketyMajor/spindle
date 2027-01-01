"""From yt-dlp's info dict to the tags Station writes (design F3 § Reglas de nombres y etiquetas)."""
import re
from collections import Counter
from dataclasses import dataclass, replace

SINGLES = "Sencillos"
VIDEO_TITLE = "título del video"
_DASH = re.compile(r"\s+[-–—]\s+")


@dataclass(frozen=True)
class Track:
    title: str
    artist: str
    albumartist: str
    album: str
    track: int | None
    year: int | None
    yt_id: str
    review: str | None  # why it should be checked later; None = a proper music release

    @property
    def single(self) -> bool:
        return self.album == SINGLES


def _year(text: str | None) -> int | None:
    return int(text[:4]) if text and text[:4].isdigit() else None


def _channel(info: dict) -> str:
    name = info.get("channel") or info.get("uploader") or ""
    return name.removesuffix(" - Topic").strip()


def _names_channel(channel: str, title: str) -> bool:
    """The title already says who uploaded it: the channel, or a variant of it ("The Consouls" / "- Consouls Jams")."""
    if channel.casefold() in title.casefold():
        return True
    words = {w for w in re.findall(r"\w+", channel.casefold()) if w not in {"the", "official", "music"}}
    tail = set(re.findall(r"\w+", _DASH.split(title)[-1].casefold())) if _DASH.search(title) else set()
    return bool(words & tail)


def name_track(info: dict, *, as_is: bool = False) -> Track:
    """One downloaded entry. `as_is` (`--tal-cual`): a video without music metadata keeps its title, by the channel."""
    channel = _channel(info)
    if info.get("track") and info.get("album"):
        artists = info.get("artists") or [channel]
        whole_album = (info.get("playlist_id") or "").startswith("OLAK5uy_")
        return Track(
            title=info["track"],
            artist=", ".join(artists),
            albumartist=artists[0],
            album=info["album"],
            track=info.get("playlist_index") if whole_album else None,
            year=_year(info.get("release_date")) or info.get("release_year"),
            yt_id=info["id"],
            review=None,
        )
    title = info.get("title") or info["id"]
    artist = channel
    if not as_is and not _names_channel(channel, title):
        parts = _DASH.split(title, maxsplit=1)
        if len(parts) == 2 and all(p.strip() for p in parts):
            artist, title = parts[0].strip(), parts[1].strip()
    return Track(title, artist, artist, SINGLES, None, _year(info.get("upload_date")), info["id"], VIDEO_TITLE)


def name_batch(infos: list[dict], *, as_is: bool = False) -> list[Track]:
    """`name_track` for each, then one album artist per album so an album never splits into two folders."""
    tracks = [name_track(i, as_is=as_is) for i in infos]
    by_album: dict[str, Counter] = {}
    for t in tracks:
        if not t.single:
            by_album.setdefault(t.album, Counter())[t.albumartist] += 1
    return [t if t.single else replace(t, albumartist=by_album[t.album].most_common(1)[0][0]) for t in tracks]
