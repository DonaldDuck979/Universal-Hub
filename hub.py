"""
Universal Hub - control your TV (and later your PC) from your phone.

Run this on your PC, then open the address it prints on your phone.
Only uses Python's standard library: nothing to install.
"""

import json
import mimetypes
import os
import sys
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import unquote, urlparse

import roku as rk

HERE = os.path.dirname(os.path.abspath(__file__))
WEB_DIR = os.path.join(HERE, "web")
CACHE_DIR = os.path.join(HERE, "cache", "icons")
CONFIG_PATH = os.path.join(HERE, "config.json")
PORT = int(os.environ.get("HUB_PORT", "8765"))

mimetypes.add_type("application/manifest+json", ".webmanifest")
mimetypes.add_type("text/javascript", ".js")


# ---------------------------------------------------------------- config
class Config:
    DEFAULTS = {
        "roku_ip": None,
        "roku_serial": None,
        "roku_name": None,
        "dock": [],      # app ids pinned to the bottom dock (max 4)
        "order": [],     # custom app order for the grid
        "hidden": [],    # app ids hidden from the grid
    }

    def __init__(self, path):
        self.path = path
        self.lock = threading.Lock()
        self.data = dict(self.DEFAULTS)
        try:
            with open(path, "r", encoding="utf-8") as f:
                self.data.update(json.load(f))
        except (OSError, ValueError):
            pass

    def get(self, key):
        with self.lock:
            return self.data.get(key)

    def update(self, **values):
        with self.lock:
            self.data.update(values)
            tmp = self.path + ".tmp"
            with open(tmp, "w", encoding="utf-8") as f:
                json.dump(self.data, f, indent=2)
            os.replace(tmp, self.path)

    def snapshot(self):
        with self.lock:
            return dict(self.data)


config = Config(CONFIG_PATH)


def current_roku():
    ip = config.get("roku_ip")
    if not ip:
        raise rk.RokuError("No TV selected yet. Open settings and pick your Roku.")
    return rk.Roku(ip)


def call_roku(fn):
    """Runs fn(roku). If the Roku moved to a new IP address, finds it again and retries once."""
    try:
        return fn(current_roku())
    except rk.RokuError as e:
        if not e.unreachable or not config.get("roku_serial"):
            raise
        for dev in rk.discover(timeout=2.5):
            if dev.get("serial") == config.get("roku_serial"):
                config.update(roku_ip=dev["ip"])
                print(f"  TV moved to a new address: {dev['ip']}")
                return fn(rk.Roku(dev["ip"]))
        raise


def select_device(ip):
    info = rk.Roku(ip).device_info()
    config.update(roku_ip=ip, roku_serial=info.get("serial"), roku_name=info.get("name"))
    return info


def sorted_apps(apps):
    order = config.get("order") or []
    pos = {app_id: i for i, app_id in enumerate(order)}
    # TV inputs (HDMI etc.) go after channels unless the user reordered them
    return sorted(apps, key=lambda a: (pos.get(a["id"], 10_000 + (500 if a["type"] == "tvin" else 0)),))


# ---------------------------------------------------------------- http
class Handler(BaseHTTPRequestHandler):
    server_version = "UniversalHub/1.0"

    def log_message(self, fmt, *args):   # keep the console quiet
        pass

    # ---- helpers
    def send_json(self, data, status=200):
        body = json.dumps(data).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Cache-Control", "no-store")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def send_bytes(self, body, ctype, cache="no-cache"):
        self.send_response(200)
        self.send_header("Content-Type", ctype)
        self.send_header("Cache-Control", cache)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def read_json(self):
        length = int(self.headers.get("Content-Length") or 0)
        if length > 100_000:
            raise ValueError("Request too large")
        raw = self.rfile.read(length) if length else b"{}"
        return json.loads(raw or b"{}")

    def handle_errors(self, fn):
        try:
            fn()
        except rk.RokuError as e:
            self.send_json({"error": str(e)}, 502)
        except (ValueError, KeyError) as e:
            self.send_json({"error": str(e)}, 400)
        except (BrokenPipeError, ConnectionResetError):
            pass
        except Exception as e:  # never crash the server
            print("  Unexpected error:", repr(e))
            self.send_json({"error": "Something went wrong on the hub."}, 500)

    # ---- routing
    def do_GET(self):
        path = unquote(urlparse(self.path).path)
        if path.startswith("/api/"):
            self.handle_errors(lambda: self.api_get(path[5:]))
        else:
            self.serve_static(path)

    def do_POST(self):
        path = unquote(urlparse(self.path).path)
        if path.startswith("/api/"):
            self.handle_errors(lambda: self.api_post(path[5:]))
        else:
            self.send_json({"error": "Not found"}, 404)

    def serve_static(self, path):
        if path in ("", "/"):
            path = "/index.html"
        full = os.path.normpath(os.path.join(WEB_DIR, path.lstrip("/")))
        if not full.startswith(WEB_DIR + os.sep) or not os.path.isfile(full):
            self.send_json({"error": "Not found"}, 404)
            return
        with open(full, "rb") as f:
            body = f.read()
        ctype = mimetypes.guess_type(full)[0] or "application/octet-stream"
        self.send_bytes(body, ctype)

    # ---- API: reads
    def api_get(self, route):
        if route == "state":
            cfg = config.snapshot()
            device, error = None, None
            if cfg["roku_ip"]:
                try:
                    device = call_roku(lambda r: r.device_info())
                except rk.RokuError as e:
                    error = str(e)
            self.send_json({
                "configured": bool(cfg["roku_ip"]),
                "device": device,
                "device_name": cfg["roku_name"],
                "error": error,
                "dock": cfg["dock"], "order": cfg["order"], "hidden": cfg["hidden"],
            })

        elif route == "discover":
            self.send_json({"devices": rk.discover()})

        elif route == "apps":
            apps = call_roku(lambda r: r.apps())
            self.send_json({"apps": sorted_apps(apps)})

        elif route == "active":
            self.send_json({"active": call_roku(lambda r: r.active_app())})

        elif route.startswith("icon/"):
            self.serve_icon(route[5:])

        else:
            self.send_json({"error": "Not found"}, 404)

    def serve_icon(self, app_id):
        safe = "".join(c for c in app_id if c.isalnum() or c in "._-")
        serial = config.get("roku_serial") or "roku"
        cache_file = os.path.join(CACHE_DIR, f"{serial}_{safe}.img")
        if os.path.isfile(cache_file):
            with open(cache_file, "rb") as f:
                data = f.read()
            ctype, body = data.split(b"\n", 1)
            self.send_bytes(body, ctype.decode(), cache="max-age=86400")
            return
        body, ctype = call_roku(lambda r: r.icon(app_id))
        if not body:
            raise rk.RokuError("No icon")
        os.makedirs(CACHE_DIR, exist_ok=True)
        with open(cache_file, "wb") as f:
            f.write(ctype.encode() + b"\n" + body)
        self.send_bytes(body, ctype, cache="max-age=86400")

    # ---- API: actions
    def api_post(self, route):
        parts = route.split("/", 1)
        action, arg = parts[0], (parts[1] if len(parts) > 1 else "")

        if action == "key":
            call_roku(lambda r: r.keypress(arg))
        elif action == "keydown":
            call_roku(lambda r: r.keydown(arg))
        elif action == "keyup":
            call_roku(lambda r: r.keyup(arg))
        elif action == "launch":
            if not arg:
                raise ValueError("Missing app id")
            call_roku(lambda r: r.launch(arg))
        elif action == "text":
            text = str(self.read_json().get("text", ""))
            call_roku(lambda r: r.type_text(text))
        elif action == "device":
            ip = str(self.read_json().get("ip", "")).strip()
            if not ip or not all(p.isdigit() and 0 <= int(p) <= 255 for p in ip.split(".")) or ip.count(".") != 3:
                raise ValueError("That doesn't look like an IP address (example: 192.168.1.42).")
            self.send_json({"device": select_device(ip)})
            return
        elif action == "roku":
            body = self.read_json()
            method, path = str(body.get("method", "GET")), str(body.get("path", ""))
            self.send_json({"body": call_roku(lambda r: r.raw(method, path))})
            return
        elif action == "layout":
            body = self.read_json()
            clean = lambda v: [str(x) for x in v][:500] if isinstance(v, list) else []
            update = {}
            if "dock" in body:
                update["dock"] = clean(body["dock"])[:4]
            if "order" in body:
                update["order"] = clean(body["order"])
            if "hidden" in body:
                update["hidden"] = clean(body["hidden"])
            config.update(**update)
        else:
            self.send_json({"error": "Not found"}, 404)
            return
        self.send_json({"ok": True})


# ---------------------------------------------------------------- startup
def auto_pick_tv():
    if config.get("roku_ip"):
        return
    print("  Looking for Roku devices on your network...")
    devices = rk.discover()
    if len(devices) == 1:
        try:
            info = select_device(devices[0]["ip"])
            print(f"  Found and selected: {info['name']} ({info['ip']})")
        except rk.RokuError as e:
            print("  Found a Roku but couldn't connect:", e)
    elif len(devices) > 1:
        print(f"  Found {len(devices)} Rokus - pick one in the app's settings.")
    else:
        print("  No Roku found yet - you can enter its IP in the app's settings.")


def main():
    try:
        server = ThreadingHTTPServer(("0.0.0.0", PORT), Handler)
    except OSError:
        print(f"Port {PORT} is already in use. Is the hub already running?")
        sys.exit(1)
    server.daemon_threads = True

    url = f"http://{rk.lan_ip()}:{PORT}"
    print()
    print("  ==============================================")
    print("   Universal Hub is running")
    print(f"   On your phone (same Wi-Fi) open:  {url}")
    print("  ==============================================")
    print("   Keep this window open. Press Ctrl+C to stop.")
    print()
    threading.Thread(target=auto_pick_tv, daemon=True).start()
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\n  Stopped.")


if __name__ == "__main__":
    main()
