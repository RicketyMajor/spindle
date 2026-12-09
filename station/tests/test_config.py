import pytest

from station.config import Config, ConfigError, load


def test_creates_defaults_when_missing(tmp_path):
    cfg, created = load(tmp_path / "station.toml")
    assert created
    assert (tmp_path / "station.toml").exists()
    assert cfg == Config(tmp_path, tmp_path / "Biblioteca", tmp_path / "Datos", tmp_path / "staging")
    assert cfg.state == tmp_path / ".station"
    assert cfg.archive == tmp_path / "Datos" / "archivo-descargas.txt"


def test_relative_and_absolute_folders(tmp_path):
    other = tmp_path / "otra"
    (tmp_path / "station.toml").write_text(f'biblioteca = "Musica"\ndatos = "{other.as_posix()}"\n', encoding="utf-8")
    cfg, created = load(tmp_path / "station.toml")
    assert not created
    assert cfg.biblioteca == tmp_path / "Musica"
    assert cfg.datos == other
    assert cfg.staging == tmp_path / "staging"


@pytest.mark.parametrize("text, part", [
    ("biblioteca = ", "station.toml"),
    ("biblioteca = 3\n", "biblioteca"),
    ("bibloteca = 'x'\n", "bibloteca"),
])
def test_invalid_toml_names_the_problem(tmp_path, text, part):
    (tmp_path / "station.toml").write_text(text, encoding="utf-8")
    with pytest.raises(ConfigError, match=part):
        load(tmp_path / "station.toml")
