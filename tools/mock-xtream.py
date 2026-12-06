#!/usr/bin/env python3
"""A pretend Xtream Codes server, for trying RealStream and RealOS without a real IPTV account.

    python3 tools/mock-xtream.py
    then sign in with server http://127.0.0.1:8899, username demo, password demo

Titles, channels and artwork are made up. Streams redirect to public sample videos
(Blender open movies from w3.org, Apple and Mux HLS test streams).
"""
import base64
import json
import random
import struct
import time
import zlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

PORT = 8899
USER, PASS = "demo", "demo"
HOST = f"http://127.0.0.1:{PORT}"

HLS = [
    "https://devstreaming-cdn.apple.com/videos/streaming/examples/bipbop_16x9/bipbop_16x9_variant.m3u8",
    "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
]
MP4 = [
    "https://media.w3.org/2010/05/sintel/trailer.mp4",
    "https://media.w3.org/2010/05/bunny/trailer.mp4",
]

rng = random.Random(7)
NOW = int(time.time())
A = ["Silent", "Midnight", "Golden", "Broken", "Last", "Hidden", "Crimson", "Northern", "Electric", "Paper",
     "Wild", "Distant", "Iron", "Velvet", "Lonely", "Burning", "Frozen", "Secret", "Glass", "Hollow"]
B = ["Harbor", "Signal", "Kingdom", "Frontier", "Garden", "Echo", "Horizon", "Machine", "River", "Summer",
     "Protocol", "Lights", "Empire", "Coast", "Orchard", "Station", "Shadows", "Tide", "Canyon", "Letters"]
PLOT = ["A {r} in {p} has {t} to {g} before {x}.", "When {x}, a {r} from {p} must {g}.",
        "Years after {x}, a {r} returns to {p} to {g}."]
ROLES = ["retired detective", "young pilot", "stubborn chef", "small-town teacher", "runaway heir", "night-shift nurse"]
PLACES = ["a drowned city", "the far north", "a quiet seaside town", "a crumbling mansion", "deep space", "1970s Melbourne"]
TIMES = ["one night", "three days", "a single summer", "forty-eight hours"]
GOALS = ["find a missing sister", "win back the family farm", "uncover a buried secret", "pull off one last job"]
THREATS = ["the storm hits", "the past catches up", "a rival closes in", "the lights go out for good"]


def plot():
    return rng.choice(PLOT).format(r=rng.choice(ROLES), p=rng.choice(PLACES), t=rng.choice(TIMES),
                                   g=rng.choice(GOALS), x=rng.choice(THREATS))


def title():
    return f"The {rng.choice(A)} {rng.choice(B)}" if rng.random() < 0.5 else f"{rng.choice(A)} {rng.choice(B)}"


VOD_CATS = [("10", "ACTION MOVIES"), ("11", "Comedy"), ("12", "Sci-Fi & Fantasy"), ("13", "Family"),
            ("14", "Documentaries"), ("15", "Thriller"), ("16", "Romance"), ("19", "Adults Only")]
SERIES_CATS = [("20", "DRAMA SERIES"), ("21", "Animation"), ("22", "Crime & Mystery"), ("23", "Comedy Series")]
LIVE_CATS = [("1", "AU | News"), ("2", "SPORTS"), ("3", "Kids"), ("4", "Music"), ("5", "Entertainment")]

PREFIXES = ["EN - ", "|EN| ", "", "", "4K - ", "[US] "]
MOVIES = []
for i in range(1, 73):
    cat = VOD_CATS[i % (len(VOD_CATS) - 1)][0] if i < 70 else "19"
    year = rng.randint(1994, 2025)
    name = f"{rng.choice(PREFIXES)}{title()} ({year})" if i % 5 else f"{title()} - {year}"
    MOVIES.append({
        "num": i, "name": name, "stream_type": "movie", "stream_id": 1000 + i,
        "stream_icon": "" if i % 9 == 0 else f"{HOST}/img/poster/{1000 + i}.png",
        "rating": f"{rng.uniform(5.2, 8.9):.1f}", "rating_5based": 3.5, "added": str(NOW - i * 3600 * 9),
        "category_id": cat, "container_extension": "mkv" if i == 7 else "mp4", "custom_sid": "", "direct_source": "",
    })
MOVIES.append({"num": 99, "name": "NOVA: The Last Echo (2020)", "stream_id": 1999, "stream_icon": f"{HOST}/img/poster/1999.png",
               "rating": 7.4, "added": NOW - 100, "category_id": "12", "container_extension": "mp4"})

GENRES = ["Drama", "Animation, Comedy", "Crime, Mystery", "Comedy", "Drama, Thriller", "Sci-Fi"]
SERIES = []
for i in range(1, 17):
    sid = 2000 + i
    SERIES.append({
        "num": i, "name": f"{rng.choice(PREFIXES)}{title()}", "series_id": sid,
        "cover": f"{HOST}/img/poster/{sid}.png", "plot": plot(), "cast": "Ava Stone, Leo Hart, Mia Chen",
        "director": "R. Kowalski", "genre": rng.choice(GENRES), "releaseDate": f"{rng.randint(2008, 2025)}-03-01",
        "last_modified": str(NOW - i * 5000), "rating": f"{rng.uniform(6.0, 9.1):.1f}",
        "backdrop_path": [f"{HOST}/img/backdrop/{sid}.png"] if i % 4 else [],
        "youtube_trailer": "", "episode_run_time": "45", "category_id": SERIES_CATS[i % len(SERIES_CATS)][0],
    })

CHANNEL_NAMES = {
    "1": ["AU: Harbour News 24", "AU: World Report", "AU: Business Live", "AU: Weather Now"],
    "2": ["Premier League TV", "NBA Courtside", "UFC Fight Night", "F1 Pit Lane", "Cricket Central", "NFL RedZone",
          "AFL Live", "Tennis Plus"],
    "3": ["Toon Town", "Little Explorers", "Story Time"],
    "4": ["Hits TV", "Chill Beats", "Retro Rewind"],
    "5": ["Velvet Drama", "Laugh Track", "Movie Vault", "Reality Rush"],
}
CHANNELS = [{"num": 0, "name": "##### AU NEWS #####", "stream_id": 3999, "stream_icon": "", "category_id": "1"}]
n = 0
for cat, names in CHANNEL_NAMES.items():
    for name in names:
        n += 1
        CHANNELS.append({"num": n, "name": name, "stream_type": "live", "stream_id": 3000 + n,
                         "stream_icon": "" if n % 7 == 0 else f"{HOST}/img/logo/{3000 + n}.png",
                         "epg_channel_id": f"ch{n}", "added": str(NOW), "category_id": cat, "tv_archive": 0})

SHOWS = ["Morning Brief", "Live Coverage", "The Big Match", "Highlights", "Cartoon Hour", "Top 40", "Film Club",
         "Late Edition", "Pre-Game Show", "Classic Replay"]


def png(w, h, seed, logo=False):
    r = random.Random(seed)
    top = [r.randint(30, 200) for _ in range(3)]
    bot = [r.randint(5, 55) for _ in range(3)]
    sun = [min(255, c + 80) for c in top]
    cx, cy = r.uniform(0.3, 0.7) * w, r.uniform(0.25, 0.55) * h
    rad = r.uniform(0.14, 0.26) * min(w, h)
    raw = bytearray()
    for y in range(h):
        t = y / max(1, h - 1)
        if logo:
            row = bytearray(b"\x00\x00\x00\x00" * w)
            dy = y - h / 2
            half = int(max(0, (h * 0.32) ** 2 - dy * dy) ** 0.5 * (w / h))
            x0, x1 = max(0, int(w / 2 - half)), min(w, int(w / 2 + half))
            if x1 > x0:
                row[x0 * 4:x1 * 4] = bytes(top + [255]) * (x1 - x0)
        else:
            col = bytes(int(top[i] * (1 - t) + bot[i] * t) for i in range(3))
            row = bytearray(col * w)
            dy = y - cy
            if abs(dy) < rad:
                half = int((rad * rad - dy * dy) ** 0.5)
                x0, x1 = max(0, int(cx - half)), min(w, int(cx + half))
                if x1 > x0:
                    row[x0 * 3:x1 * 3] = bytes(sun) * (x1 - x0)
        raw += b"\x00" + row

    def chunk(tag, data):
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    color_type = 6 if logo else 2
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, color_type, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(bytes(raw), 6)) + chunk(b"IEND", b""))


IMAGE_CACHE = {}


def series_info(sid):
    r = random.Random(sid)
    seasons = r.randint(1, 3)
    episodes = {}
    for s in range(1, seasons + 1):
        episodes[str(s)] = [{
            "id": str(sid * 100 + s * 10 + e), "episode_num": e, "season": s,
            "title": f"Show - S{s:02d}E{e:02d} - {title()}" if e % 3 else f"Show - S{s:02d}E{e:02d}",
            "container_extension": "mp4",
            "info": {"movie_image": f"{HOST}/img/still/{sid * 100 + s * 10 + e}.png" if e % 2 else "",
                     "plot": plot(), "duration_secs": r.randint(1300, 3200), "rating": 7.1},
        } for e in range(1, r.randint(5, 9))]
    base = next(x for x in SERIES if x["series_id"] == sid)
    return {"seasons": [], "info": {**base, "backdrop_path": base["backdrop_path"]}, "episodes": episodes}


def vod_info(vid):
    m = next((x for x in MOVIES if x["stream_id"] == vid), None)
    if not m:
        return {"info": [], "movie_data": {}}
    r = random.Random(vid)
    return {"info": {"movie_image": m["stream_icon"], "plot": plot(), "cast": "Nora Vale, Theo Brandt, Sam Okafor",
                     "director": "J. Marlowe", "genre": r.choice(["Action, Adventure", "Comedy", "Drama", "Thriller", "Sci-Fi"]),
                     "releasedate": "2021-05-14", "duration_secs": r.randint(5400, 8400), "rating": m["rating"],
                     "backdrop_path": [f"{HOST}/img/backdrop/{vid}.png"] if vid % 3 else [], "youtube_trailer": ""},
            "movie_data": {"stream_id": vid, "name": m["name"], "container_extension": m["container_extension"]}}


def short_epg(stream_id):
    start = NOW - NOW % 1800
    r = random.Random(stream_id)
    out = []
    for k in range(4):
        s = start + k * 1800
        out.append({"title": base64.b64encode(r.choice(SHOWS).encode()).decode(),
                    "description": base64.b64encode(b"Made-up programme for testing.").decode(),
                    "start": time.strftime("%Y-%m-%d %H:%M:%S", time.gmtime(s)),
                    "end": time.strftime("%Y-%m-%d %H:%M:%S", time.gmtime(s + 1800)),
                    "start_timestamp": str(s), "stop_timestamp": str(s + 1800)})
    return {"epg_listings": out}


class Handler(BaseHTTPRequestHandler):
    def log_message(self, fmt, *args):
        pass

    def send(self, code, body=b"", ctype="application/json", headers=None):
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        for k, v in (headers or {}).items():
            self.send_header(k, v)
        self.end_headers()
        self.wfile.write(body)

    def do_HEAD(self):
        self.do_GET()

    def do_GET(self):
        url = urlparse(self.path)
        parts = [p for p in url.path.split("/") if p]
        if url.path.endswith("player_api.php"):
            q = {k: v[0] for k, v in parse_qs(url.query).items()}
            if (q.get("username"), q.get("password")) != (USER, PASS):
                return self.send(200, json.dumps({"user_info": {"auth": 0}}).encode())
            action = q.get("action")
            cats = lambda lst: [{"category_id": a, "category_name": b, "parent_id": 0} for a, b in lst]
            data = {
                None: {"user_info": {"username": USER, "auth": 1, "status": "Active", "exp_date": str(NOW + 86400 * 120),
                                     "is_trial": "0", "active_cons": "0", "max_connections": "2"},
                       "server_info": {"url": "127.0.0.1", "port": str(PORT), "server_protocol": "http"}},
                "get_live_categories": cats(LIVE_CATS), "get_vod_categories": cats(VOD_CATS),
                "get_series_categories": cats(SERIES_CATS), "get_live_streams": CHANNELS,
                "get_vod_streams": MOVIES, "get_series": SERIES,
            }.get(action)
            if action == "get_series_info":
                data = series_info(int(q.get("series_id", 0)))
            elif action == "get_vod_info":
                data = vod_info(int(q.get("vod_id", 0)))
            elif action == "get_short_epg":
                data = short_epg(int(q.get("stream_id", 0)))
            return self.send(200, json.dumps(data if data is not None else []).encode())
        if len(parts) == 3 and parts[0] == "img":
            kind, ident = parts[1], int(parts[2].split(".")[0])
            key = (kind, ident)
            if key not in IMAGE_CACHE:
                size = {"poster": (240, 360), "backdrop": (960, 540), "still": (320, 180), "logo": (240, 140)}.get(kind, (200, 200))
                IMAGE_CACHE[key] = png(size[0], size[1], ident, logo=(kind == "logo"))
            return self.send(200, IMAGE_CACHE[key], "image/png", {"Cache-Control": "max-age=86400"})
        if len(parts) == 4 and parts[0] in ("live", "movie", "series"):
            if (parts[1], parts[2]) != (USER, PASS):
                return self.send(403, b"forbidden", "text/plain")
            ident = int(parts[3].split(".")[0])
            target = HLS[ident % len(HLS)] if parts[0] == "live" else MP4[ident % len(MP4)]
            return self.send(302, b"", "text/plain", {"Location": target})
        self.send(404, b"not found", "text/plain")


if __name__ == "__main__":
    print(f"Pretend Xtream server on {HOST}  (username {USER}, password {PASS})")
    ThreadingHTTPServer(("127.0.0.1", PORT), Handler).serve_forever()
