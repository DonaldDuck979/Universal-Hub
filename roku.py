"""
Roku driver for Universal Hub.

Talks to Roku devices using Roku's External Control Protocol (ECP),
a plain HTTP API every Roku TV / stick exposes on port 8060 of your
local network. No account, no cloud, no API key.
"""

import re
import socket
import time
import urllib.error
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET

ECP_PORT = 8060
SSDP_ADDR = ("239.255.255.250", 1900)

# Every key the hub is allowed to send. Anything else is rejected.
KEYS = {
    "Home", "Back", "Select", "Up", "Down", "Left", "Right",
    "Play", "Rev", "Fwd", "InstantReplay", "Info", "Search",
    "Backspace", "Enter",
    "VolumeUp", "VolumeDown", "VolumeMute",          # Roku TVs / soundbars only
    "Power", "PowerOff", "PowerOn",                  # Roku TVs only
    "ChannelUp", "ChannelDown", "InputTuner",
    "InputHDMI1", "InputHDMI2", "InputHDMI3", "InputHDMI4", "InputAV1",
    "FindRemote",
}

NETWORK_ACCESS_HELP = (
    "The Roku refused the command. On the TV go to Settings > System > "
    "Advanced system settings > Control by mobile apps > Network access "
    "and set it to Default or Permissive."
)


class RokuError(Exception):
    """A friendly, user-facing error."""

    def __init__(self, message, unreachable=False):
        super().__init__(message)
        self.unreachable = unreachable


def _text(el, tag, default=""):
    found = el.find(tag)
    return found.text.strip() if found is not None and found.text else default


class Roku:
    def __init__(self, ip, timeout=3.0):
        self.ip = ip
        self.base = f"http://{ip}:{ECP_PORT}"
        self.timeout = timeout

    # ---------- low level ----------
    def _request(self, method, path, timeout=None):
        req = urllib.request.Request(
            self.base + path,
            data=b"" if method == "POST" else None,
            method=method,
        )
        try:
            with urllib.request.urlopen(req, timeout=timeout or self.timeout) as resp:
                return resp.read(), resp.headers.get("Content-Type", "")
        except urllib.error.HTTPError as e:
            if e.code == 403:
                raise RokuError(NETWORK_ACCESS_HELP)
            if e.code == 404:
                raise RokuError("The Roku doesn't support that command.")
            raise RokuError(f"The Roku returned an error (HTTP {e.code}).")
        except (urllib.error.URLError, OSError):
            raise RokuError(
                f"Can't reach the Roku at {self.ip}. Make sure it's on and "
                "on the same Wi-Fi as this computer.",
                unreachable=True,
            )

    def _post(self, path):
        self._request("POST", path)

    def _get_xml(self, path):
        body, _ = self._request("GET", path)
        try:
            return ET.fromstring(body)
        except ET.ParseError:
            raise RokuError("The Roku sent back something unexpected.")

    # ---------- commands ----------
    @staticmethod
    def _check_key(key):
        if key not in KEYS:
            raise ValueError(f"Unknown key: {key}")

    def keypress(self, key):
        self._check_key(key)
        self._post(f"/keypress/{key}")

    def keydown(self, key):
        self._check_key(key)
        self._post(f"/keydown/{key}")

    def keyup(self, key):
        self._check_key(key)
        self._post(f"/keyup/{key}")

    def type_text(self, text):
        """Types text into whatever text box is open on the TV (search, login...)."""
        for ch in text[:200]:
            self._post("/keypress/Lit_" + urllib.parse.quote(ch, safe=""))

    def launch(self, app_id):
        self._post("/launch/" + urllib.parse.quote(str(app_id), safe=""))

    # ---------- queries ----------
    def apps(self):
        root = self._get_xml("/query/apps")
        out = []
        for app in root.findall("app"):
            out.append({
                "id": app.get("id", ""),
                "name": (app.text or "").strip() or app.get("id", ""),
                "type": app.get("type", "appl"),   # appl = channel, tvin = TV input
            })
        return out

    def active_app(self):
        root = self._get_xml("/query/active-app")
        app = root.find("app")
        if app is None:
            return None
        app_id = app.get("id")
        name = (app.text or "").strip()
        if not app_id:          # Roku home screen has no id
            return {"id": None, "name": name or "Home"}
        return {"id": app_id, "name": name}

    def device_info(self):
        root = self._get_xml("/query/device-info")
        name = (_text(root, "user-device-name")
                or _text(root, "friendly-device-name")
                or _text(root, "model-name")
                or "Roku")
        return {
            "ip": self.ip,
            "name": name,
            "model": _text(root, "model-name"),
            "serial": _text(root, "serial-number"),
            "is_tv": _text(root, "is-tv").lower() == "true",
            "power": _text(root, "power-mode"),
        }

    def raw(self, method, path):
        """Any ECP request, for features added to the UI later."""
        if method not in ("GET", "POST") or not re.fullmatch(r"/[A-Za-z0-9/_.%?=&,:+-]*", path) or ".." in path:
            raise ValueError("Bad request")
        body, _ = self._request(method, path)
        return body.decode("utf-8", errors="replace")

    def icon(self, app_id):
        body, ctype = self._request(
            "GET", "/query/icon/" + urllib.parse.quote(str(app_id), safe=""), timeout=5
        )
        return body, (ctype or "image/png")


# ---------- discovery ----------
def lan_ip():
    """Best guess at this computer's address on the home network."""
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        s.connect(("10.255.255.255", 1))   # no packets are actually sent
        return s.getsockname()[0]
    except OSError:
        return "127.0.0.1"
    finally:
        s.close()


def discover(timeout=3.0):
    """Finds Roku devices on the local network with SSDP. Returns a list of dicts."""
    msg = (
        "M-SEARCH * HTTP/1.1\r\n"
        "Host: 239.255.255.250:1900\r\n"
        'Man: "ssdp:discover"\r\n'
        "ST: roku:ecp\r\n"
        "MX: 2\r\n\r\n"
    ).encode()

    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM, socket.IPPROTO_UDP)
    sock.setsockopt(socket.IPPROTO_IP, socket.IP_MULTICAST_TTL, 2)
    # Windows PCs often have extra virtual adapters (WSL, VPNs, VirtualBox);
    # force the search out of the real network card.
    try:
        sock.setsockopt(socket.IPPROTO_IP, socket.IP_MULTICAST_IF,
                        socket.inet_aton(lan_ip()))
    except OSError:
        pass
    sock.settimeout(0.4)

    ips = []
    try:
        for _ in range(2):
            sock.sendto(msg, SSDP_ADDR)
        end = time.time() + timeout
        while time.time() < end:
            try:
                data, _ = sock.recvfrom(4096)
            except socket.timeout:
                continue
            except OSError:
                break
            m = re.search(r"(?im)^location:\s*http://([\d.]+):\d+", data.decode(errors="ignore"))
            if m and m.group(1) not in ips:
                ips.append(m.group(1))
    finally:
        sock.close()

    devices = []
    for ip in ips:
        try:
            devices.append(Roku(ip, timeout=2).device_info())
        except RokuError:
            devices.append({"ip": ip, "name": f"Roku ({ip})", "model": "", "serial": ""})
    return devices
