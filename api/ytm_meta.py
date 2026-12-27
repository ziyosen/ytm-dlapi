#!/usr/bin/env python3
"""Metadata YouTube Music via sigma67/ytmusicapi (MIT).
Hanya metadata: search, beranda, radio/antrean, lirik, saran.
TIDAK mengambil stream audio. Input JSON stdin, output JSON stdout.
Tanpa cookie/akun pengguna."""
import json, sys

def thumb(t):
    th = t.get('thumbnails') or []
    return th[-1].get('url', '') if th else ''

def lagu(t):
    artists = t.get('artists') or []
    album = t.get('album') or {}
    return {
        'videoId': t.get('videoId') or '',
        'title': t.get('title') or '',
        'artist': artists[0].get('name', '') if artists else '',
        'album': album.get('name', '') if isinstance(album, dict) else '',
        'duration': t.get('duration') or '',
        'cover': thumb(t) or ('https://i.ytimg.com/vi/%s/mqdefault.jpg' % t['videoId'] if t.get('videoId') else ''),
    }

def main():
    req = json.load(sys.stdin)
    aksi = req.get('aksi')
    from ytmusicapi import YTMusic
    yt = YTMusic(language='en', location='ID')
    if aksi == 'search':
        q = str(req.get('q', ''))[:120]
        jenis = req.get('jenis') or 'songs'
        hasil = yt.search(q, filter=jenis, limit=25)
        if jenis == 'albums':
            data = [{'albumId': a.get('browseId') or '', 'playlistId': a.get('playlistId') or '',
                     'name': a.get('title') or '',
                     'artist': (a.get('artists') or [{}])[0].get('name', ''),
                     'year': a.get('year') or '', 'cover': thumb(a)} for a in hasil]
        else:
            data = [lagu(t) for t in hasil if t.get('videoId')]
        print(json.dumps({'ok': True, 'sumber': 'ytmusicapi', 'data': data}))
    elif aksi == 'home':
        # get_home tanpa login = playlist global; section kurasi ID lebih relevan.
        sections = []
        for judul, q in [('Lagu Indonesia populer', 'lagu indonesia populer'),
                         ('Dangdut & koplo', 'dangdut koplo terbaru'),
                         ('Lagu viral', 'lagu viral indonesia')]:
            tracks = [lagu(t) for t in yt.search(q, filter='songs', limit=12) if t.get('videoId')]
            if tracks:
                sections.append({'title': judul, 'tracks': tracks})
        print(json.dumps({'ok': True, 'sumber': 'ytmusicapi', 'sections': sections}))
    elif aksi == 'radio':
        w = yt.get_watch_playlist(videoId=req['videoId'], limit=25, radio=True)
        tracks = [lagu(t) for t in (w.get('tracks') or []) if t.get('videoId')]
        print(json.dumps({'ok': True, 'sumber': 'ytmusicapi', 'tracks': tracks,
                          'lyricsId': w.get('lyrics') or ''}))
    elif aksi == 'lyrics':
        w = yt.get_watch_playlist(videoId=req['videoId'], limit=1)
        lid = w.get('lyrics')
        if not lid:
            print(json.dumps({'ok': True, 'lyrics': '', 'source': ''})); return
        l = yt.get_lyrics(lid)
        print(json.dumps({'ok': True, 'lyrics': l.get('lyrics') or '',
                          'source': l.get('source') or ''}))
    elif aksi == 'suggestions':
        print(json.dumps({'ok': True, 'data': yt.get_search_suggestions(str(req.get('q', ''))[:80])[:8]}))
    else:
        print(json.dumps({'ok': False, 'error': 'aksi tidak dikenal'}))

if __name__ == '__main__':
    try:
        main()
    except Exception as e:
        print(json.dumps({'ok': False, 'error': type(e).__name__}))
