"""`station.toml`: where the library lives (design F3 § Arquitectura)."""
import tomllib
from dataclasses import dataclass
from pathlib import Path

DEFAULT_ROOT = Path.home() / "Music" / "Spindle"
FOLDERS = {"biblioteca": "Biblioteca", "datos": "Datos", "staging": "staging"}
DEFAULT_TOML = """\
# Spindle Station (docs/diseno/F3.md). Rutas relativas a esta carpeta, o absolutas.
biblioteca = "Biblioteca"
datos = "Datos"
staging = "staging"
"""


class ConfigError(Exception):
    """`station.toml` can't be used; the message is for the user."""


@dataclass(frozen=True)
class Config:
    root: Path
    biblioteca: Path
    datos: Path
    staging: Path

    @property
    def state(self) -> Path:
        """beets config, database and log; never synced."""
        return self.root / ".station"

    @property
    def archive(self) -> Path:
        """yt-dlp download archive (SPEC 6.3: no duplicates)."""
        return self.datos / "archivo-descargas.txt"


def load(path: Path | None = None) -> tuple[Config, bool]:
    """Reads `station.toml`, creating it with the defaults when missing. Returns (config, created)."""
    path = path or DEFAULT_ROOT / "station.toml"
    created = not path.exists()
    if created:
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(DEFAULT_TOML, encoding="utf-8")
    try:
        data = tomllib.loads(path.read_text(encoding="utf-8"))
    except tomllib.TOMLDecodeError as e:
        raise ConfigError(f"{path.name} inválido: {e}") from e
    unknown = sorted(set(data) - set(FOLDERS))
    if unknown:
        raise ConfigError(f"clave desconocida en {path.name}: {', '.join(unknown)}")
    folders = {}
    for key, default in FOLDERS.items():
        value = data.get(key, default)
        if not isinstance(value, str) or not value:
            raise ConfigError(f"{key} debe ser una ruta (texto)")
        folders[key] = path.parent / value  # an absolute value replaces the parent
    return Config(root=path.parent, **folders), created
