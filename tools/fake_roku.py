"""
A pretend Roku for testing the hub without a TV.

    python tools/fake_roku.py

Then in the hub's settings, connect to IP 127.0.0.1.
Every button you press is printed here.
"""

import struct
import zlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import unquote

APPS = [
    ("12", "Netflix", (229, 9, 20)),
    ("837", "YouTube", (255, 0, 0)),
    ("2285", "Hulu", (28, 231, 131)),
    ("291097", "Disney+", (17, 60, 207)),
    ("61322", "Max", (0, 40, 220)),
    ("13", "Prime Video", (0, 168, 225)),
    ("22297", "Spotify", (30, 215, 96)),
    ("50539", "Twitch", (145, 70, 255)),
    ("151908", "The Roku Channel", (102, 45, 145)),
    ("tvinput.hdmi1", "HDMI 1", (60, 60, 70)),
    ("tvinput.hdmi2", "HDMI 2", (60, 60, 70)),
]
STATE = {"active": None}


def png(w, h, rgb):
    raw = b"".join(b"\x00" + bytes(rgb) * w for _ in range(h))
    def chunk(t, d):
        return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xFFFFFFFF)
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b""))


class H(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def reply(self, body, ctype="text/xml", code=200):
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        p = unquote(self.path)
        if p == "/query/device-info":
            self.reply(b"""<device-info><serial-number>FAKE123</serial-number>
<user-device-name>Living Room TV</user-device-name><model-name>TCL Roku TV</model-name>
<is-tv>true</is-tv><power-mode>PowerOn</power-mode></device-info>""")
        elif p == "/query/apps":
            items = "".join(
                f'<app id="{i}" type="{"tvin" if i.startswith("tvinput") else "appl"}" version="1.0">{n}</app>'
                for i, n, _ in APPS)
            self.reply(f"<apps>{items}</apps>".encode())
        elif p == "/query/active-app":
            a = STATE["active"]
            inner = f'<app id="{a[0]}">{a[1]}</app>' if a else "<app>Roku</app>"
            self.reply(f"<active-app>{inner}</active-app>".encode())
        elif p.startswith("/query/icon/"):
            app_id = p.split("/")[-1]
            for i, n, rgb in APPS:
                if i == app_id:
                    if app_id == "50539":           # pretend one icon is missing
                        return self.reply(b"", "image/png", 404)
                    return self.reply(png(290, 218, rgb), "image/png")
            self.reply(b"", code=404)
        else:
            self.reply(b"", code=404)

    def do_POST(self):
        p = unquote(self.path)
        print("  TV received:", p)
        if p.startswith("/launch/"):
            app_id = p.split("/", 2)[2]
            STATE["active"] = next(((i, n) for i, n, _ in APPS if i == app_id), None)
        if p == "/keypress/Home":
            STATE["active"] = None
        self.reply(b"", code=200)


if __name__ == "__main__":
    print("Fake Roku listening on 127.0.0.1:8060")
    ThreadingHTTPServer(("127.0.0.1", 8060), H).serve_forever()
