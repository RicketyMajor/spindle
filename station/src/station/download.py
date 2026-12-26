"""yt-dlp: best audio as is, SponsorBlock `music_offtopic` cut, square cover (design F3 § Opciones de yt-dlp)."""
import shutil
from dataclasses import dataclass, field
from pathlib import Path

from yt_dlp import YoutubeDL
from yt_dlp.postprocessor import PostProcessor

OFFTOPIC = ["music_offtopic"]  # SPEC 6.3: never intro/outro for music
# centre crop to the shorter side; the quotes protect the filter's commas
SQUARE = ["-c:v", "mjpeg", "-vf", "crop='min(iw,ih)':'min(iw,ih)'"]


class ToolMissing(Exception):
    """A system program Station needs is not installed; the message says how to install it."""


def require_ffmpeg() -> None:
    if not shutil.which("ffmpeg"):
        raise ToolMissing("falta ffmpeg; instálalo con: winget install Gyan.FFmpeg")


def options(batch: Path, archive: Path) -> dict:
    """Same as `yt-dlp -x --sponsorblock-remove music_offtopic --convert-thumbnails jpg --embed-thumbnail`, minus metadata."""
    return {
        "format": "bestaudio/best",
        "outtmpl": str(batch / "%(title)s [%(id)s].%(ext)s"),
        "download_archive": str(archive),
        "writethumbnail": True,
        "allow_playlist_files": False,  # --no-write-playlist-metafiles: an album's own thumbnail would stay in staging
        "ignoreerrors": True,  # one failing video doesn't stop the batch
        "windowsfilenames": True,
        "postprocessors": [
            {"key": "SponsorBlock", "categories": OFFTOPIC, "when": "after_filter"},
            {"key": "FFmpegThumbnailsConvertor", "format": "jpg", "when": "before_dl"},
            {"key": "FFmpegExtractAudio"},  # no preferredcodec: copy the audio stream
            {"key": "ModifyChapters", "remove_sponsor_segments": OFFTOPIC},  # no force_keyframes: no re-encode
            {"key": "EmbedThumbnail"},
        ],
        "postprocessor_args": {"thumbnailsconvertor+ffmpeg_o": SQUARE},
    }


class _Log:
    """yt-dlp logger: keeps errors and archive skips for the summary; progress stays quiet."""

    def __init__(self):
        self.errors: list[str] = []
        self.skipped = 0

    def debug(self, msg: str) -> None:
        if "has already been recorded in the archive" in msg:
            self.skipped += 1

    def info(self, msg: str) -> None:
        pass

    def warning(self, msg: str) -> None:
        pass

    def error(self, msg: str) -> None:
        self.errors.append(msg)


class _Collect(PostProcessor):
    """Runs after the file reaches its final name: `info["filepath"]` is the audio file to tag."""

    def __init__(self, sink: list[dict]):
        super().__init__()
        self.sink = sink

    def run(self, info):
        self.sink.append(dict(info))  # yt-dlp later pops the keys shared with the parent info from this dict
        print(f"bajada: {info.get('title')}")
        return [], info


@dataclass
class Downloaded:
    infos: list[dict] = field(default_factory=list)
    errors: list[str] = field(default_factory=list)
    skipped: int = 0


def download(urls: list[str], batch: Path, archive: Path) -> Downloaded:
    """Downloads into `batch` (network). Failures don't raise: they come back in `errors`."""
    batch.mkdir(parents=True, exist_ok=True)
    archive.parent.mkdir(parents=True, exist_ok=True)
    log, result = _Log(), Downloaded()
    with YoutubeDL({**options(batch, archive), "logger": log}) as ydl:
        ydl.add_post_processor(_Collect(result.infos), when="after_move")
        ydl.download(urls)
    result.errors, result.skipped = log.errors, log.skipped
    return result
