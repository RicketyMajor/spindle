from station.naming import SINGLES, VIDEO_TITLE, Track, name_batch, name_track

ALBUM_SONG = {
    "id": "aaa", "title": "Desafinado", "track": "Desafinado", "album": "Getz/Gilberto",
    "artists": ["Stan Getz", "João Gilberto"], "channel": "Stan Getz - Topic",
    "release_date": "19640301", "release_year": 1997, "playlist_index": 2, "playlist_id": "OLAK5uy_abc",
}


def test_album_song_from_a_whole_album():
    t = name_track(ALBUM_SONG)
    assert t == Track("Desafinado", "Stan Getz, João Gilberto", "Stan Getz", "Getz/Gilberto", 2, 1964, "aaa", None)
    assert not t.single


def test_lone_song_of_an_album_has_no_number_and_uses_release_year_without_date():
    info = {**ALBUM_SONG, "playlist_id": None, "playlist_index": None, "release_date": None}
    t = name_track(info)
    assert (t.album, t.track, t.year) == ("Getz/Gilberto", None, 1997)


def test_song_from_a_user_playlist_is_not_numbered():
    t = name_track({**ALBUM_SONG, "playlist_id": "PLxyz", "playlist_index": 7})
    assert t.track is None


def test_video_whose_title_names_the_channel_keeps_its_title():
    t = name_track({"id": "FXIyse1sFnc", "title": "Snowman (Earthbound) Cool Jazz Cover - The Consouls",
                    "channel": "The Consouls", "upload_date": "20210305"})
    assert t == Track("Snowman (Earthbound) Cool Jazz Cover - The Consouls", "The Consouls", "The Consouls",
                      SINGLES, None, 2021, "FXIyse1sFnc", VIDEO_TITLE)
    assert t.single


def test_video_artist_dash_title_is_split():
    t = name_track({"id": "b", "title": "Mon Laferte – Tu Falta de Querer", "channel": "Some Uploader"})
    assert (t.artist, t.title, t.albumartist, t.review) == ("Mon Laferte", "Tu Falta de Querer", "Mon Laferte", VIDEO_TITLE)


def test_video_without_dash_uses_the_channel_minus_topic():
    t = name_track({"id": "c", "title": "Summers Theme (Earthbound) Jazz Cover", "uploader": "Foo - Topic"})
    assert (t.artist, t.title) == ("Foo", "Summers Theme (Earthbound) Jazz Cover")


def test_as_is_keeps_title_and_channel_even_with_a_dash():
    t = name_track({"id": "WBENdM0SMBM", "title": "Earthbound - Super Monday Jam #10", "channel": "The Consouls"}, as_is=True)
    assert (t.artist, t.title, t.album) == ("The Consouls", "Earthbound - Super Monday Jam #10", SINGLES)


def test_batch_unifies_album_artist_per_album():
    a = {**ALBUM_SONG, "id": "1", "artists": ["Stan Getz", "João Gilberto"]}
    b = {**ALBUM_SONG, "id": "2", "artists": ["Stan Getz", "João Gilberto"]}
    c = {**ALBUM_SONG, "id": "3", "artists": ["Astrud Gilberto", "Stan Getz"]}
    single = {"id": "4", "title": "x", "channel": "Astrud Gilberto"}
    tracks = name_batch([a, b, c, single])
    assert [t.albumartist for t in tracks] == ["Stan Getz", "Stan Getz", "Stan Getz", "Astrud Gilberto"]
    assert tracks[2].artist == "Astrud Gilberto, Stan Getz"


def test_a_title_ending_in_a_variant_of_the_channel_is_not_split():
    # "- Consouls Jams" is the channel's name (The Consouls) with a suffix: the song was parsed as the artist
    title = "Song of Storms (The Legend of Zelda: Ocarina of Time) Funk Version - Consouls Jams"
    t = name_track({"id": "F5PVvPaA5D4", "title": title, "channel": "The Consouls", "upload_date": "20240101"})
    assert (t.artist, t.title, t.album) == ("The Consouls", title, SINGLES)

