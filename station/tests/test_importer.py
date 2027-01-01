import time

from station.config import load
from station.importer import beets_config, flag_review, import_batch, leftovers
from station.naming import SINGLES, VIDEO_TITLE, Track
from station.tags import write_tags


def test_config_yaml(tmp_path):
    cfg, _ = load(tmp_path / "station.toml")
    text = beets_config(cfg, ["musicbrainz", "lastgenre"])
    assert f"directory: {(tmp_path / 'Biblioteca').as_posix()}" in text
    assert f"library: {(tmp_path / '.station' / 'library.db').as_posix()}" in text
    assert "quiet_fallback: asis" in text and "move: yes" in text and "duplicate_action: merge" in text
    assert '"album::^Sencillos$": $albumartist/Sencillos/$title' in text
    assert "default: $albumartist/%if{$original_year,$original_year,$year} - $album%aunique{}/%if{$track,$track }$title" in text
    assert "plugins: [musicbrainz, lastgenre]" in text
    assert "lastgenre: {count: 2, whitelist: yes, canonical: no, source: album}" in text
    assert "zero: {fields: original_year, original_year: ['^0+$']}" in text  # an unknown original date is 0, not a tag
    assert "fetchart: {maxwidth: 1200}" in text  # a MusicBrainz match fetched a 3659 px, 6.7 MB cover into every track


def test_import_lays_out_albums_and_singles(tmp_path, audio):
    cfg, _ = load(tmp_path / "station.toml")
    batch = cfg.staging / "lote"
    for n, title in ((1, "Primera"), (2, "Segunda")):
        write_tags(audio(f"{n}.opus", batch / "albumes"), Track(title, "Ensayo Uno", "Ensayo Uno", "Señales", n, 2019, f"al{n}", None))
    single = Track("Snowman (Earthbound) Cool Jazz Cover - The Consouls", "The Consouls", "The Consouls", SINGLES, None, 2021,
                   "FXIyse1sFnc", VIDEO_TITLE)
    write_tags(audio("s.opus", batch / "sencillos"), single)
    since = time.time()
    assert import_batch(cfg, batch, plugins=[]) == []
    lib = cfg.biblioteca
    assert (lib / "Ensayo Uno" / "2019 - Señales" / "01 Primera.opus").exists()
    assert (lib / "Ensayo Uno" / "2019 - Señales" / "02 Segunda.opus").exists()
    assert (lib / "The Consouls" / "Sencillos" / "Snowman (Earthbound) Cool Jazz Cover - The Consouls.opus").exists()
    assert leftovers(batch) == []
    assert flag_review(cfg, since, {"FXIyse1sFnc": VIDEO_TITLE}) == (3, 3)


def test_lone_album_song_has_no_number(tmp_path, audio):
    cfg, _ = load(tmp_path / "station.toml")
    batch = cfg.staging / "lote"
    write_tags(audio("x.opus", batch / "albumes"), Track("Wave", "Antônio Carlos Jobim", "Antônio Carlos Jobim", "Wave", None, 1967, "w", None))
    assert import_batch(cfg, batch, plugins=[]) == []
    assert (cfg.biblioteca / "Antônio Carlos Jobim" / "1967 - Wave" / "Wave.opus").exists()



def test_another_song_of_an_album_joins_it(tmp_path, audio):
    # quiet mode skips a duplicate album: a second lone song of "Wave" stayed in staging
    cfg, _ = load(tmp_path / "station.toml")
    for n, title in ((1, "Wave"), (2, "Triste")):
        batch = cfg.staging / f"lote{n}"
        write_tags(audio(f"{n}.opus", batch / "albumes"), Track(title, "Antônio Carlos Jobim", "Antônio Carlos Jobim", "Wave", None, 1967, f"w{n}", None))
        assert import_batch(cfg, batch, plugins=[]) == []
        assert leftovers(batch) == []
    folder = cfg.biblioteca / "Antônio Carlos Jobim" / "1967 - Wave"
    assert sorted(p.name for p in folder.iterdir()) == ["Triste.opus", "Wave.opus"]


def test_review_reasons(tmp_path, audio):
    from beets.library import Library

    cfg, _ = load(tmp_path / "station.toml")
    batch = cfg.staging / "lote"
    write_tags(audio("a.opus", batch / "albumes"), Track("A", "B", "B", "C", None, 2000, "y1", None))
    write_tags(audio("s.opus", batch / "sencillos"), Track("T", "B", "B", SINGLES, None, None, "y2", VIDEO_TITLE))
    since = time.time()
    import_batch(cfg, batch, plugins=[])
    flag_review(cfg, since, {"y2": VIDEO_TITLE})
    lib = Library(str(cfg.state / "library.db"), str(cfg.biblioteca))
    assert sorted(i.get("station_revisar") for i in lib.items()) == ["sin coincidencia", VIDEO_TITLE]


def test_review_writes_db_tags_to_as_is_files(tmp_path, audio):
    """beets writes tags on import only when it applies a match: as-is files would miss lastgenre's genres."""
    import mutagen
    from beets.library import Library

    cfg, _ = load(tmp_path / "station.toml")
    batch = cfg.staging / "lote"
    write_tags(audio("a.opus", batch / "albumes"), Track("A", "B", "B", "C", None, 2000, "y1", None))
    since = time.time()
    import_batch(cfg, batch, plugins=[])
    lib = Library(str(cfg.state / "library.db"), str(cfg.biblioteca))
    item = next(iter(lib.items()))
    item.genres = ["Bossa Nova", "Jazz"]  # what lastgenre stores during the import
    item.store()
    lib._close()
    flag_review(cfg, since, {})
    assert "; ".join(mutagen.File(item.filepath)["genre"]) == "Bossa Nova; Jazz"


def test_files_without_original_date_get_no_originaldate_tag(tmp_path, audio):
    """beets keeps original_year=0 for an unknown original date and wrote it as ORIGINALDATE=0000."""
    import mutagen

    cfg, _ = load(tmp_path / "station.toml")
    batch = cfg.staging / "lote"
    write_tags(audio("a.opus", batch / "albumes"), Track("A", "B", "B", "C", None, 2000, "y1", None))
    write_tags(audio("s.opus", batch / "sencillos"), Track("T", "B", "B", SINGLES, None, 2001, "y2", VIDEO_TITLE))
    since = time.time()
    import_batch(cfg, batch, plugins=["zero"])
    flag_review(cfg, since, {})
    files = [p for p in cfg.biblioteca.rglob("*.opus")]
    assert len(files) == 2
    for path in files:
        tags = {k.upper(): v for k, v in mutagen.File(path).tags.items()}
        assert "ORIGINALDATE" not in tags and "ORIGINALYEAR" not in tags, {k: v for k, v in tags.items() if "ORIG" in k}
