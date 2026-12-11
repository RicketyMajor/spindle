"""yt-dlp breaks when YouTube changes; Station only warns (Windows locks the running station.exe)."""
from datetime import date

MAX_AGE = 14


def age_days(version: str, today: date) -> int | None:
    try:
        y, m, d = (int(x) for x in version.split(".")[:3])
        return (today - date(y, m, d)).days
    except ValueError:
        return None


def old_ytdlp_warning(version: str, today: date) -> str | None:
    days = age_days(version, today)
    if days is None or days <= MAX_AGE:
        return None
    return f"yt-dlp tiene {days} días; actualiza con: uv tool upgrade spindle-station"
