from pathlib import Path

import pytest

from station import download
from station.download import ToolMissing, options, require_ffmpeg


def test_options_keep_audio_and_trim_only_offtopic(tmp_path):
    o = options(tmp_path / "lote", tmp_path / "Datos" / "archivo-descargas.txt")
    assert o["format"] == "bestaudio/best"
    assert o["download_archive"] == str(tmp_path / "Datos" / "archivo-descargas.txt")
    assert o["outtmpl"] == str(tmp_path / "lote" / "%(title)s [%(id)s].%(ext)s")
    assert o["ignoreerrors"] and o["writethumbnail"]
    pps = {p["key"]: p for p in o["postprocessors"]}
    assert list(pps) == ["SponsorBlock", "FFmpegThumbnailsConvertor", "FFmpegExtractAudio", "ModifyChapters", "EmbedThumbnail"]
    assert pps["SponsorBlock"]["categories"] == ["music_offtopic"]
    assert pps["ModifyChapters"]["remove_sponsor_segments"] == ["music_offtopic"]
    assert "force_keyframes" not in pps["ModifyChapters"]
    assert "preferredcodec" not in pps["FFmpegExtractAudio"]  # no re-encoding
    assert "FFmpegMetadata" not in pps  # it would write YouTube's "Music" genre
    assert o["postprocessor_args"]["thumbnailsconvertor+ffmpeg_o"] == ["-c:v", "mjpeg", "-vf", "crop='min(iw,ih)':'min(iw,ih)'"]


def test_require_ffmpeg(monkeypatch):
    monkeypatch.setattr(download.shutil, "which", lambda name: None)
    with pytest.raises(ToolMissing, match="winget install Gyan.FFmpeg"):
        require_ffmpeg()
    monkeypatch.setattr(download.shutil, "which", lambda name: "C:/ffmpeg.exe")
    require_ffmpeg()


def test_log_counts_archive_skips_and_errors():
    log = download._Log()
    log.debug("[download] abc: has already been recorded in the archive")
    log.debug("[download]  45.0% of 3MiB")
    log.error("ERROR: [youtube] xyz: Video unavailable")
    assert (log.skipped, log.errors) == (1, ["ERROR: [youtube] xyz: Video unavailable"])


def test_collect_keeps_a_copy():
    """yt-dlp pops the keys shared with the parent info after each format (YoutubeDL "Remove copied info")."""
    sink: list[dict] = []
    info = {"id": "abc", "title": "Wave", "filepath": "x.opus"}
    download._Collect(sink).run(info)
    info.clear()
    assert sink == [{"id": "abc", "title": "Wave", "filepath": "x.opus"}]


def test_options_skip_the_playlist_thumbnail(tmp_path):
    # an album link would leave "Album - … [OLAK5uy_…].jpg" in staging and the batch folder never empties
    assert options(tmp_path / "lote", tmp_path / "a.txt")["allow_playlist_files"] is False
