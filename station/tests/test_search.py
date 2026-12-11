import json
from pathlib import Path

from station.search import Choice, line, pick, rank

RESULTS = json.loads((Path(__file__).parent / "data" / "songs.json").read_text(encoding="utf-8"))


def test_rank_puts_songs_with_album_first_and_keeps_three():
    got = rank(RESULTS)
    assert [c.video_id for c in got] == ["v2", "v3", "v4"]
    assert got[0] == Choice("v2", "Wave", "Antônio Carlos Jobim", "Wave", "1967", "2:52")
    assert got[1].artist == "Tom Jobim, Miúcha"
    assert got[0].url == "https://music.youtube.com/watch?v=v2"


def test_rank_without_results():
    assert rank([]) == []


def test_line():
    assert line(1, rank(RESULTS)[0]) == "1  Wave · Antônio Carlos Jobim · Wave · 1967 · 2:52"
    assert line(2, Choice("x", "T", "A", None, None, None)) == "2  T · A · sin álbum"


def test_pick(capsys):
    choices = rank(RESULTS)
    assert pick(choices, read=lambda _: "") == choices[0]
    assert pick(choices, read=lambda _: "3") == choices[2]
    assert pick(choices, read=lambda _: "q") is None
    assert pick(choices, read=lambda _: "9") is None
    assert "opción inválida" in capsys.readouterr().out
