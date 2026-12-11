from datetime import date

from station.ages import age_days, old_ytdlp_warning


def test_age_days():
    assert age_days("2026.10.26", date(2026, 11, 10)) == 15
    assert age_days("2026.10.26.232415", date(2026, 10, 26)) == 0  # nightly
    assert age_days("unknown", date(2026, 11, 10)) is None


def test_warning_only_after_two_weeks():
    assert old_ytdlp_warning("2026.10.27", date(2026, 11, 10)) is None
    assert old_ytdlp_warning("2026.10.26", date(2026, 11, 10)) == "yt-dlp tiene 15 días; actualiza con: uv tool upgrade spindle-station"
