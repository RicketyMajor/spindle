"""beets as Station's organizer (design F3 § Flujo de importar), run as `python -m beets` with its own BEETSDIR."""
import os
import subprocess
import sys
from pathlib import Path

from station.config import Config
from station.tags import read_yt_id

PLUGINS = ["musicbrainz", "fetchart", "embedart", "lastgenre", "zero"]
AUDIO = {".opus", ".m4a", ".mp3", ".flac", ".ogg", ".wav", ".aac"}
NO_MATCH = "sin coincidencia"
YEAR = "%if{$original_year,$original_year,$year}"
NUMBERED = "%if{$track,$track }$title"  # a lone song of an album has no number (SPEC 4.2)


def beets_config(cfg: Config, plugins: list[str]) -> str:
    """beets `config.yaml` (paths per SPEC 4.2; queries checked in order, `album::` is a regex)."""
    return f"""\
directory: {cfg.biblioteca.as_posix()}
library: {(cfg.state / "library.db").as_posix()}
statefile: {(cfg.state / "state.pickle").as_posix()}
import:
  move: yes
  write: yes
  quiet: yes
  quiet_fallback: asis
  group_albums: yes
  duplicate_action: merge
  resume: no
  incremental: no
  log: {(cfg.state / "import.log").as_posix()}
paths:
  "album::^Sencillos$": $albumartist/Sencillos/$title
  comp: Varios artistas/{YEAR} - $album%aunique{{}}/{NUMBERED}
  singleton: $artist/Sencillos/$title
  default: $albumartist/{YEAR} - $album%aunique{{}}/{NUMBERED}
plugins: [{", ".join(plugins)}]
lastgenre: {{count: 2, whitelist: yes, canonical: no, source: album}}
fetchart: {{maxwidth: 1200}}
zero: {{fields: original_year, original_year: ['^0+$']}}
"""


def _beet(cfg: Config, args: list[str]) -> list[str]:
    env = {**os.environ, "BEETSDIR": str(cfg.state), "PYTHONIOENCODING": "utf-8", "PYTHONUTF8": "1"}
    done = subprocess.run([sys.executable, "-m", "beets", *args], env=env, capture_output=True, text=True, encoding="utf-8")
    lines = (done.stdout + done.stderr).splitlines()
    return [line for line in lines if done.returncode or "error" in line.lower()]


def import_batch(cfg: Config, folder: Path, plugins: list[str] = PLUGINS) -> list[str]:
    """Quiet import: strong MusicBrainz match → retag; else as is. Moves only what beets took."""
    cfg.state.mkdir(parents=True, exist_ok=True)
    (cfg.state / "config.yaml").write_text(beets_config(cfg, plugins), encoding="utf-8")
    singles, albums = folder / "sencillos", folder / "albumes"
    errors: list[str] = []
    if singles.is_dir():
        errors += _beet(cfg, ["import", "--singletons", str(singles)])
    if albums.is_dir():
        errors += _beet(cfg, ["import", str(albums)])
    if not singles.is_dir() and not albums.is_dir():
        errors += _beet(cfg, ["import", str(folder)])  # a Bandcamp or CD folder
    return errors


def flag_review(cfg: Config, since: float, reasons: dict[str, str]) -> tuple[int, int]:
    """Marks what was imported as is (no MusicBrainz id) with `station_revisar` and writes its tags. Returns (imported, flagged)."""
    from beets.library import Library  # heavy import, only when importing

    lib = Library(str(cfg.state / "library.db"), str(cfg.biblioteca))
    imported = flagged = 0
    # ponytail: scans every item; fine for a personal library (thousands). Use an `added:` query if it grows.
    for item in lib.items():
        if item.added < since:
            continue
        imported += 1
        if not item.mb_trackid:
            item["station_revisar"] = reasons.get(read_yt_id(item.filepath) or "", NO_MATCH)
            item.store()
            # beets writes tags on import only when it applies a match: lastgenre's genres stay in the DB.
            # No `zero` plugin in this process: an unknown original date (0) must not become ORIGINALDATE=0000.
            item.try_write(tags={} if item.original_year else {"original_year": None})
            flagged += 1
    lib._close()
    return imported, flagged


def leftovers(folder: Path) -> list[Path]:
    """Audio files still in the batch: beets skipped them (duplicate or error)."""
    return sorted(p for p in folder.rglob("*") if p.suffix.lower() in AUDIO) if folder.exists() else []
