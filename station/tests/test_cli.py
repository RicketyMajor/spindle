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


def test_importar_without_staging_says_so(tmp_path, capsys):
    assert cli.main(["--config", str(tmp_path / "station.toml"), "importar"]) == 0
    assert "no hay nada en staging" in capsys.readouterr().out


def test_bad_config_is_a_clear_error(tmp_path, capsys):
    (tmp_path / "station.toml").write_text("x = 1\n", encoding="utf-8")
    assert cli.main(["--config", str(tmp_path / "station.toml"), "importar"]) == 2
    assert "clave desconocida" in capsys.readouterr().err
