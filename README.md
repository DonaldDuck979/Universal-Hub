# Universal Hub: Phase 1 (TV)

Control your Roku TV from your phone: a phone-style app launcher plus a full remote.
It runs on your PC and talks to the Roku over your home Wi-Fi. No accounts, no cloud.

## Setup (about 5 minutes)

1. **Install Python** (if you don't have it): https://www.python.org/downloads/
   During setup, tick **"Add python.exe to PATH"**.
2. **Unzip** this folder anywhere, e.g. `Documents\universal-hub`.
3. **Double-click `Start Hub.bat`.**
   - When Windows Firewall asks, allow access on **Private networks**.
   - The window shows an address like `http://192.168.1.23:8765`.
4. **On your phone** (same Wi-Fi), open that address in Chrome.
   It finds your Roku automatically. If it doesn't, type the TV's IP
   (on the Roku: Settings › Network › About).
5. **Add it to your home screen:** in Chrome, tap ⋮ › *Add to Home screen*.

### One-time Roku setting
If buttons don't do anything, go to the TV's
**Settings › System › Advanced system settings › Control by mobile apps › Network access**
and set it to **Default** or **Permissive**.

## Using it

| Where | What |
|---|---|
| **Apps tab** | Tap an app to open it on the TV. The app that's currently open has a green ring. |
| **Long-press an app** | Pin it to the dock (up to 4), move it, or hide it |
| **Quick bar** | Back, rewind, play/pause, fast-forward, volume |
| **Remote tab** | Full remote: d-pad, OK, back, home, replay, options (✱), power, volume |
| **Hold a button** | Arrows, rewind/fast-forward and volume repeat while held |
| **Keyboard button** | Type into the TV's search boxes from your phone keyboard |

Notes:
- Volume and power only work on **Roku TVs** and Roku soundbars, not on streaming sticks.
- Your dock, order and hidden apps are saved in `config.json` and stay put across restarts.
- If your router gives the TV a new IP, the hub finds it again on its own.

## Start with Windows (optional)
Press `Win + R`, type `shell:startup`, and put a shortcut to `Start Hub.bat` in that folder.

## Test without a TV
Run `python tools\fake_roku.py` in one window and the hub in another,
then connect to IP `127.0.0.1` in settings. The fake TV prints every button press.

## Files
- `hub.py`: the server (Python standard library only, nothing to `pip install`)
- `roku.py`: Roku driver (discovery, keys, apps, icons, typing)
- `web/`: the phone interface
- `tools/fake_roku.py`: pretend Roku for testing

## Android app (no PC needed)
The `android/` folder is a native Android app that uses the same launcher and remote, but
talks to the Roku directly from your phone. It also adds:
- **Widgets:** a remote bar (play/pause, skip, volume) and a dock of your pinned apps.
- **One-tap icons:** long-press an app › *Add to phone home screen*. You get, for example, a
  "Netflix" icon that opens Netflix on the TV.
- **Quick settings button:** TV Play/Pause in the swipe-down panel.
- **Volume buttons:** your phone's volume buttons control the TV while the app is open.

### Updates
Every push to this repo builds the app on GitHub and publishes it as a release.
The app checks for updates when it opens:
- **Interface changes** (`web/`) download in the background. Tap *Reload* on the banner to apply them, with no reinstall.
- **App changes** (`android/`) show *App update available*. Tap *Install* and confirm.

If a downloaded interface update ever fails to start, the app throws it away and uses the
version built into it.

## Roadmap
- **PC control:** Spotify/media keys, PC volume, app launcher, sleep/lock, added as a
  second device in the same app.
