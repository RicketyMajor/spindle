"""Text requests (E7): YouTube Music songs, the official song with an album first."""
from collections.abc import Callable
from dataclasses import dataclass


@dataclass(frozen=True)
class Choice:
    video_id: str
    title: str
    artist: str
    album: str | None
    year: str | None
    duration: str | None

    @property
    def url(self) -> str:
        return f"https://music.youtube.com/watch?v={self.video_id}"


def rank(results: list[dict], n: int = 3) -> list[Choice]:
    songs = [r for r in results if r.get("videoId")]
    songs.sort(key=lambda r: not (r.get("album") or {}).get("name"))  # stable: API order within each group
    return [
        Choice(r["videoId"], r.get("title") or "", ", ".join(a["name"] for a in r.get("artists") or []),
               (r.get("album") or {}).get("name"), r.get("year"), r.get("duration"))
        for r in songs[:n]
    ]


def line(i: int, c: Choice) -> str:
    return "  ".join([str(i), " · ".join(x for x in (c.title, c.artist, c.album or "sin álbum", c.year, c.duration) if x)])


def pick(choices: list[Choice], read: Callable[[str], str] = input) -> Choice | None:
    answer = read(f"elige 1–{len(choices)} (enter = 1, q = salir): ").strip().lower()
    if answer == "":
        return choices[0]
    if answer.isdigit() and 1 <= int(answer) <= len(choices):
        return choices[int(answer) - 1]
    if answer != "q":
        print("opción inválida")
    return None


def search_songs(query: str) -> list[dict]:
    """YouTube Music search without an account (network)."""
    from ytmusicapi import YTMusic

    return YTMusic().search(query, filter="songs")
