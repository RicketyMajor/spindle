import pytest
from mutagen import File

from station.naming import Track
from station.tags import read_yt_id, write_tags

T = Track("Desafinado", "Stan Getz, João Gilberto", "Stan Getz", "Getz/Gilberto", 2, 1964, "abc123", None)


def test_opus_tags(audio):
    path = audio("a.opus")
    write_tags(path, T)
    f = File(path)
    assert f["TITLE"] == ["Desafinado"] and f["ARTIST"] == ["Stan Getz, João Gilberto"]
    assert f["ALBUMARTIST"] == ["Stan Getz"] and f["ALBUM"] == ["Getz/Gilberto"]
    assert f["TRACKNUMBER"] == ["2"] and f["DATE"] == ["1964"] and f["YT_ID"] == ["abc123"]
    assert "GENRE" not in f
    assert read_yt_id(path) == "abc123"


def test_m4a_tags(audio):
    path = audio("a.m4a")
    write_tags(path, T)
    f = File(path)
    assert f["\xa9nam"] == ["Desafinado"] and f["aART"] == ["Stan Getz"] and f["\xa9alb"] == ["Getz/Gilberto"]
    assert f["trkn"] == [(2, 0)] and f["\xa9day"] == ["1964"]
    assert bytes(f["----:com.apple.iTunes:YT_ID"][0]) == b"abc123"
    assert "\xa9gen" not in f
    assert read_yt_id(path) == "abc123"


def test_missing_number_and_year_are_left_out(audio):
    path = audio("b.opus")
    write_tags(path, Track("x", "y", "y", "Sencillos", None, None, "id", "título del video"))
    f = File(path)
    assert "TRACKNUMBER" not in f and "DATE" not in f


def test_unknown_format(tmp_path):
    with pytest.raises(ValueError, match="formato"):
        write_tags(tmp_path / "a.mp3", T)


def test_read_yt_id_without_tag(audio):
    assert read_yt_id(audio("c.opus")) is None
