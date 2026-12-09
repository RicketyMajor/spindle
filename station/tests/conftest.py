import shutil
import subprocess
from pathlib import Path

import pytest

CODECS = {".opus": ["-c:a", "libopus"], ".m4a": ["-c:a", "aac"]}


@pytest.fixture
def audio(tmp_path):
    """Factory for tiny real audio files (1 s sine). Skips the test without ffmpeg."""
    if not shutil.which("ffmpeg"):
        pytest.skip("ffmpeg no está en el PATH")

    def make(name: str, folder: Path = tmp_path) -> Path:
        path = folder / name
        path.parent.mkdir(parents=True, exist_ok=True)
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "sine=frequency=440:duration=1",
                        *CODECS[path.suffix], "-metadata", "genre=Music", str(path)], check=True)
        return path

    return make
