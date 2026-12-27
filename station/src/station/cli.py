"""Spindle Station command line (design F3)."""
import argparse
import sys
import time
from datetime import date, datetime
from importlib.metadata import version
from pathlib import Path

from yt_dlp.version import __version__ as YTDLP_VERSION

from station import importer
from station.ages import old_ytdlp_warning
from station.config import ConfigError, load
from station.download import ToolMissing, download, require_ffmpeg
from station.naming import name_batch
from station.search import line, pick, rank, search_songs
from station.tags import write_tags

PLUGINS_IN_USE = importer.PLUGINS
read = input  # tests replace it


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(prog="station", description="Spindle Station: baja, etiqueta y organiza tu música para Spindle.")
    parser.add_argument("--version", action="version", version=f"station {version('spindle-station')}")
    parser.add_argument("--config", type=Path, help="station.toml (por defecto ~/Music/Spindle/station.toml)")
    sub = parser.add_subparsers(dest="command")
    imp = sub.add_parser("importar", help="importa una carpeta (o lo que quedó en staging) a la biblioteca")
    imp.add_argument("carpeta", nargs="?", type=Path)
    baj = sub.add_parser("bajar", help="baja de YouTube y lo importa")
    baj.add_argument("--tal-cual", action="store_true", help="videos sin datos de música: el título tal cual y el canal como artista")
    baj.add_argument("objetivo", nargs="+", help="enlaces (o un texto para buscar)")
    return parser


def plural(n: int, one: str, many: str) -> str:
    return f"{n} {one if n == 1 else many}"


def summarize(imported: int, flagged: int, left: list[Path], errors: list[str]) -> list[str]:
    lines = [f"{plural(imported, 'pista', 'pistas')} en biblioteca"]
    if flagged:
        lines.append(f"{flagged} para revisar")
    if left:
        lines.append(f"{plural(len(left), 'quedó', 'quedaron')} en staging:")
        lines += [f"  {p.name}" for p in left]
    return lines + errors


def run_import(cfg, folders: list[Path], reasons: dict[str, str]) -> int:
    since = time.time()
    errors: list[str] = []
    for folder in folders:
        errors += importer.import_batch(cfg, folder, PLUGINS_IN_USE)
    imported, flagged = importer.flag_review(cfg, since, reasons)
    left = [p for f in folders for p in importer.leftovers(f)]
    print("\n".join(summarize(imported, flagged, left, errors)))
    return 1 if left else 0


def cmd_importar(cfg, args) -> int:
    if args.carpeta:
        folders = [args.carpeta]
    else:
        folders = sorted(p for p in cfg.staging.glob("*") if p.is_dir()) if cfg.staging.exists() else []
        if not folders:
            print("no hay nada en staging")
            return 0
    code = run_import(cfg, folders, {})
    for f in folders:
        if f.resolve().is_relative_to(cfg.staging.resolve()):  # never a user's own folder (a CD, Bandcamp)
            prune(f)
    return code


def batch_folder(cfg) -> Path:
    return cfg.staging / datetime.now().strftime("%Y-%m-%d_%H%M%S")


def stage(batch: Path, infos: list[dict], as_is: bool) -> dict[str, str]:
    """Tags each download and sorts it into sencillos/ or albumes/ for beets. Returns {yt_id: review reason}."""
    reasons = {}
    for info, track in zip(infos, name_batch(infos, as_is=as_is)):
        path = Path(info["filepath"])
        write_tags(path, track)
        target = batch / ("sencillos" if track.single else "albumes")
        target.mkdir(parents=True, exist_ok=True)
        path.replace(target / path.name)
        if track.review:
            reasons[track.yt_id] = track.review
    return reasons


def cmd_bajar(cfg, args) -> int:
    warning = old_ytdlp_warning(YTDLP_VERSION, date.today())
    if warning:
        print(warning)
    try:
        require_ffmpeg()
    except ToolMissing as e:
        print(f"station: {e}", file=sys.stderr)
        return 2
    targets = [t for t in args.objetivo if t.startswith("http")]
    if len(targets) != len(args.objetivo):  # a text request: the words are one query
        query = " ".join(t for t in args.objetivo if not t.startswith("http"))
        choices = rank(search_songs(query))
        if not choices:
            print(f'sin resultados para "{query}"')
            return 1
        for i, c in enumerate(choices, 1):
            print(line(i, c))
        chosen = pick(choices, read=read)
        if chosen is None:
            return 1
        targets.append(chosen.url)
    batch = batch_folder(cfg)
    got = download(targets, batch, cfg.archive)
    if got.skipped:
        print(f"{got.skipped} ya {'estaba' if got.skipped == 1 else 'estaban'}")
    if got.errors:
        print(f"{plural(len(got.errors), 'falló', 'fallaron')}:")
        print("\n".join(f"  {e}" for e in got.errors))
    code = run_import(cfg, [batch], stage(batch, got.infos, args.tal_cual)) if got.infos else 0
    prune(batch)
    return 1 if got.errors else code


def prune(folder: Path) -> None:
    """Removes the batch's empty folders; whatever beets skipped stays for the user."""
    for d in sorted((p for p in folder.rglob("*") if p.is_dir()), reverse=True) + [folder]:
        if d.is_dir() and not any(d.iterdir()):
            d.rmdir()


def main(argv: list[str] | None = None) -> int:
    parser = build_parser()
    args = parser.parse_args(argv)
    if not args.command:
        parser.print_help()
        return 0
    try:
        cfg, created = load(args.config)
    except ConfigError as e:
        print(f"station: {e}", file=sys.stderr)
        return 2
    if created:
        print(f"creé {cfg.root / 'station.toml'} con los valores por defecto")
    return {"importar": cmd_importar, "bajar": cmd_bajar}[args.command](cfg, args)
