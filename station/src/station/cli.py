"""Spindle Station command line (design F3)."""
import argparse
import sys
import time
from importlib.metadata import version
from pathlib import Path

from station import importer
from station.config import ConfigError, load

PLUGINS_IN_USE = importer.PLUGINS


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(prog="station", description="Spindle Station: baja, etiqueta y organiza tu música para Spindle.")
    parser.add_argument("--version", action="version", version=f"station {version('spindle-station')}")
    parser.add_argument("--config", type=Path, help="station.toml (por defecto ~/Music/Spindle/station.toml)")
    sub = parser.add_subparsers(dest="command")
    imp = sub.add_parser("importar", help="importa una carpeta (o lo que quedó en staging) a la biblioteca")
    imp.add_argument("carpeta", nargs="?", type=Path)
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
    return run_import(cfg, folders, {})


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
    return {"importar": cmd_importar}[args.command](cfg, args)
