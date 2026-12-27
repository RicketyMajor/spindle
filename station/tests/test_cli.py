import pytest

from station import cli
from station.cli import main
from station.naming import Track
from station.tags import write_tags


def test_version(capsys):
    with pytest.raises(SystemExit) as exit_info:
        main(["--version"])
    assert exit_info.value.code == 0
    assert capsys.readouterr().out.strip() == "station 0.1.0"


def test_no_args_prints_help(capsys):
    assert main([]) == 0
    assert "Spindle Station" in capsys.readouterr().out



def test_importar_a_folder(tmp_path, audio, capsys, monkeypatch):
    monkeypatch.setattr(cli, "PLUGINS_IN_USE", [])
    toml = tmp_path / "station.toml"
    folder = tmp_path / "cd"
    write_tags(audio("1.opus", folder), Track("Uno", "Coro", "Coro", "Disco", 1, 2020, "c1", None))
    assert cli.main(["--config", str(toml), "importar", str(folder)]) == 0
    out = capsys.readouterr().out
    assert "1 pista en biblioteca" in out and "1 para revisar" in out
    assert (tmp_path / "Biblioteca" / "Coro" / "2020 - Disco" / "01 Uno.opus").exists()



def test_importar_staging_removes_the_emptied_batch(tmp_path, audio, capsys, monkeypatch):
    # a retried batch left staging/<lote>/albumes/ behind, empty
    monkeypatch.setattr(cli, "PLUGINS_IN_USE", [])
    batch = tmp_path / "staging" / "lote"
    write_tags(audio("1.opus", batch / "albumes"), Track("Uno", "Coro", "Coro", "Disco", None, 2020, "c1", None))
    assert cli.main(["--config", str(tmp_path / "station.toml"), "importar"]) == 0
    assert not batch.exists()


def test_importar_without_staging_says_so(tmp_path, capsys):
    assert cli.main(["--config", str(tmp_path / "station.toml"), "importar"]) == 0
    assert "no hay nada en staging" in capsys.readouterr().out


def test_bad_config_is_a_clear_error(tmp_path, capsys):
    (tmp_path / "station.toml").write_text("x = 1\n", encoding="utf-8")
    assert cli.main(["--config", str(tmp_path / "station.toml"), "importar"]) == 2
    assert "clave desconocida" in capsys.readouterr().err


def test_bajar_tags_and_imports(tmp_path, audio, capsys, monkeypatch):
    from station.download import Downloaded

    monkeypatch.setattr(cli, "PLUGINS_IN_USE", [])
    monkeypatch.setattr(cli, "require_ffmpeg", lambda: None)

    def fake(urls, batch, archive):
        a = audio("Desafinado [d1].opus", batch)
        v = audio("Snowman [FXIyse1sFnc].opus", batch)
        return Downloaded(infos=[
            {"id": "d1", "filepath": str(a), "track": "Desafinado", "album": "Getz/Gilberto", "artists": ["Stan Getz"],
             "release_date": "19640301", "playlist_id": "OLAK5uy_x", "playlist_index": 2},
            {"id": "FXIyse1sFnc", "filepath": str(v), "title": "Snowman (Earthbound) Cool Jazz Cover - The Consouls",
             "channel": "The Consouls", "upload_date": "20210305"},
        ], errors=["ERROR: [youtube] zzz: Video unavailable"], skipped=1)

    monkeypatch.setattr(cli, "download", fake)
    code = cli.main(["--config", str(tmp_path / "station.toml"), "bajar", "https://music.youtube.com/playlist?list=OLAK5uy_x"])
    out = capsys.readouterr().out
    assert code == 1  # one video failed
    assert "2 pistas en biblioteca" in out and "1 ya estaba" in out and "1 falló" in out and "Video unavailable" in out
    lib = tmp_path / "Biblioteca"
    assert (lib / "Stan Getz" / "1964 - Getz_Gilberto" / "02 Desafinado.opus").exists()  # beets: path_sep_replace "_"
    assert (lib / "The Consouls" / "Sencillos" / "Snowman (Earthbound) Cool Jazz Cover - The Consouls.opus").exists()
    assert list((tmp_path / "staging").iterdir()) == []  # the batch's empty folders are gone


def test_bajar_text_searches_and_downloads_the_pick(tmp_path, capsys, monkeypatch):
    import json
    from pathlib import Path

    from station.download import Downloaded

    results = json.loads((Path(__file__).parent / "data" / "songs.json").read_text(encoding="utf-8"))
    monkeypatch.setattr(cli, "require_ffmpeg", lambda: None)
    monkeypatch.setattr(cli, "search_songs", lambda q: results if q == "jobim wave" else [])
    monkeypatch.setattr(cli, "read", lambda prompt: "2")
    seen = []
    monkeypatch.setattr(cli, "download", lambda urls, batch, archive: seen.append(urls) or Downloaded())
    assert cli.main(["--config", str(tmp_path / "station.toml"), "bajar", "jobim", "wave"]) == 0
    assert seen == [["https://music.youtube.com/watch?v=v3"]]
    assert "1  Wave · Antônio Carlos Jobim · Wave · 1967 · 2:52" in capsys.readouterr().out
    assert cli.main(["--config", str(tmp_path / "station.toml"), "bajar", "nada"]) == 1
    assert 'sin resultados para "nada"' in capsys.readouterr().out


def test_bajar_warns_when_ytdlp_is_old(tmp_path, capsys, monkeypatch):
    from station.download import Downloaded

    monkeypatch.setattr(cli, "YTDLP_VERSION", "2020.01.01")
    monkeypatch.setattr(cli, "require_ffmpeg", lambda: None)
    monkeypatch.setattr(cli, "download", lambda urls, batch, archive: Downloaded())
    assert cli.main(["--config", str(tmp_path / "station.toml"), "bajar", "https://x"]) == 0
    assert "actualiza con: uv tool upgrade spindle-station" in capsys.readouterr().out
