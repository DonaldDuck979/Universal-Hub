/* Universal Hub - phone UI */
"use strict";

const $ = (s, root = document) => root.querySelector(s);
/* Running inside the Android app? Then talk to the TV through the app instead of a PC. */
const NATIVE = typeof window.HubNative !== "undefined";
if (NATIVE) document.documentElement.classList.add("native");
const $$ = (s, root = document) => [...root.querySelectorAll(s)];

/* ---------------- icons ---------------- */
const ICONS = {
  gear: '<path d="M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6Z"/><path d="M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1Z"/>',
  power: '<path d="M12 3v9"/><path d="M6.3 7.3a8 8 0 1 0 11.4 0"/>',
  back: '<path d="M9 14 4 9l5-5"/><path d="M4 9h11a5 5 0 0 1 0 10h-3"/>',
  home: '<path d="M3 10.5 12 3l9 7.5"/><path d="M5 9.5V20h5v-6h4v6h5V9.5"/>',
  chev: '<path d="m9 6 6 6-6 6"/>',
  replay: '<path d="M3 12a9 9 0 1 0 3-6.7L3 8"/><path d="M3 3v5h5"/>',
  star: '<path d="M12 3v18M4.2 7.5l15.6 9M4.2 16.5l15.6-9"/>',
  keyboard: '<rect x="2.5" y="6" width="19" height="12" rx="2.5"/><path d="M6.5 10h.01M10 10h.01M13.5 10h.01M17 10h.01M7.5 14h9"/>',
  rev: '<path d="M11 19 2 12l9-7v14Z" fill="currentColor"/><path d="M22 19l-9-7 9-7v14Z" fill="currentColor"/>',
  fwd: '<path d="m13 19 9-7-9-7v14Z" fill="currentColor"/><path d="m2 19 9-7-9-7v14Z" fill="currentColor"/>',
  playpause: '<path d="M3 5v14l9-7-9-7Z" fill="currentColor"/><path d="M15 5v14M20 5v14" stroke-width="2.6"/>',
  minus: '<path d="M5 12h14"/>',
  plus: '<path d="M12 5v14M5 12h14"/>',
  mute: '<path d="M11 5 6 9H3v6h3l5 4V5Z"/><path d="m16 9 5 6M21 9l-5 6"/>',
  close: '<path d="M6 6l12 12M18 6 6 18"/>',
  search: '<circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/>',
  tv: '<rect x="2.5" y="4" width="19" height="13" rx="2"/><path d="M8 21h8M12 17v4"/>',
  play: '<path d="M6 4v16l14-8L6 4Z"/>',
  pin: '<path d="M12 17v5"/><path d="M9 3h6l-1 6 4 4v2H6v-2l4-4-1-6Z"/>',
  unpin: '<path d="M12 17v5"/><path d="M9 3h6l-1 6 4 4v2H6v-2l4-4-1-6Z"/><path d="M3 3l18 18"/>',
  left: '<path d="m15 6-6 6 6 6"/>',
  right: '<path d="m9 6 6 6-6 6"/>',
  eyeoff: '<path d="M3 3l18 18"/><path d="M10.6 5.1A9.8 9.8 0 0 1 12 5c6 0 10 7 10 7a17 17 0 0 1-3.2 3.9M6.6 6.6C3.9 8.4 2 12 2 12s4 7 10 7a9.7 9.7 0 0 0 5.4-1.6"/><path d="M9.9 9.9a3 3 0 0 0 4.2 4.2"/>',
  eye: '<path d="M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12Z"/><circle cx="12" cy="12" r="3"/>',
};
const svg = (name) =>
  `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${ICONS[name] || ""}</svg>`;

function paintIcons(root = document) {
  $$("[data-icon]", root).forEach((el) => {
    if (!el.dataset.painted) {
      el.insertAdjacentHTML("afterbegin", svg(el.dataset.icon));
      el.dataset.painted = "1";
    }
  });
}

/* ---------------- state ---------------- */
const state = {
  configured: false,
  device: null,
  apps: [],
  dock: [],
  order: [],
  hidden: [],
  active: null,
  showHidden: false,
  view: "apps",
  connected: null,
};

/* ---------------- network ---------------- */
const nativePending = new Map();
let nativeSeq = 0;
window.__hubReply = (id, status, text) => {
  const done = nativePending.get(id);
  nativePending.delete(id);
  if (done) done({ status, text });
};
function nativeCall(method, path, body) {
  return new Promise((resolve) => {
    const id = ++nativeSeq;
    nativePending.set(id, resolve);
    window.HubNative.request(id, method, path, body === undefined ? "" : JSON.stringify(body));
  });
}

async function api(path, { method = "GET", body } = {}) {
  if (NATIVE) {
    const { status, text } = await nativeCall(body !== undefined ? "POST" : method, path, body);
    let data = {};
    try { data = JSON.parse(text || "{}"); } catch {}
    if (status >= 400) throw new Error(data.error || "Something went wrong.");
    return data;
  }
  const opts = { method };
  if (body !== undefined) {
    opts.method = "POST";
    opts.headers = { "Content-Type": "application/json" };
    opts.body = JSON.stringify(body);
  }
  let res;
  try {
    res = await fetch("/api/" + path, opts);
  } catch {
    throw new Error("Can't reach the hub. Is it still running on your PC?");
  }
  let data = {};
  try { data = await res.json(); } catch {}
  if (!res.ok) throw new Error(data.error || "Something went wrong.");
  return data;
}
const post = (path, body) => api(path, { method: "POST", body });

const buzz = (ms = 8) => { try { navigator.vibrate && navigator.vibrate(ms); } catch {} };

let toastTimer;
function toast(msg, isError = false) {
  const t = $("#toast");
  t.textContent = msg;
  t.classList.toggle("error", isError);
  t.classList.add("show");
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => t.classList.remove("show"), isError ? 5000 : 2600);
}

let lastErrorAt = 0;
function reportError(err) {
  // Avoid a wall of toasts when holding a button with the TV off
  if (Date.now() - lastErrorAt < 1500) return;
  lastErrorAt = Date.now();
  toast(err.message, true);
  setConnected(false);
}

/* ---------------- keys ---------------- */
const inFlight = new Set();
function sendKey(key) {
  if (inFlight.has(key)) return;           // don't pile up repeats on slow Wi-Fi
  inFlight.add(key);
  post("key/" + key)
    .then(() => setConnected(true))
    .catch(reportError)
    .finally(() => inFlight.delete(key));
}

/** Press handling with instant response and optional hold-to-repeat. */
function bindPress(el, onPress, { repeat = false } = {}) {
  let delay, interval;
  const stop = () => {
    clearTimeout(delay);
    clearInterval(interval);
    el.classList.remove("pressed");
  };
  el.addEventListener("pointerdown", (e) => {
    if (e.button > 0) return;
    e.preventDefault();
    try { el.setPointerCapture(e.pointerId); } catch {}
    el.classList.add("pressed");
    buzz();
    onPress();
    if (repeat) {
      delay = setTimeout(() => {
        interval = setInterval(() => { buzz(4); onPress(); }, 130);
      }, 420);
    }
  });
  ["pointerup", "pointercancel", "lostpointercapture"].forEach((t) => el.addEventListener(t, stop));
  el.addEventListener("contextmenu", (e) => e.preventDefault());
}

$$("[data-key]").forEach((el) => {
  bindPress(el, () => sendKey(el.dataset.key), { repeat: el.hasAttribute("data-repeat") });
});

/* ---------------- views ---------------- */
function setView(view) {
  state.view = view;
  $$(".view").forEach((v) => v.classList.toggle("active", v.id === "view-" + view));
  $$(".seg").forEach((b) => b.classList.toggle("active", b.dataset.view === view));
  $(".segmented").dataset.view = view;
  $("#bottom").classList.toggle("away", view !== "apps");
  try { localStorage.setItem("hub.view", view); } catch {}
  document.dispatchEvent(new CustomEvent("hub:view", { detail: view }));
}
$$(".seg").forEach((b) => b.addEventListener("click", () => { buzz(); setView(b.dataset.view); }));

/* ---------------- status ---------------- */
function setConnected(ok) {
  state.connected = ok;
  $("#statusDot").className = "dot " + (ok ? "on" : ok === false ? "off" : "");
}

function renderStatus() {
  const name = state.device?.name || state.deviceName || (state.configured ? "TV" : "No TV");
  $("#tvName").textContent = name;
  let now;
  if (!state.configured) now = "Tap to set up";
  else if (state.connected === false) now = "Not connected";
  else if (state.device && state.device.power && state.device.power !== "PowerOn") now = "Screen off";
  else now = state.active ? (state.active.id ? "Watching " + state.active.name : "Roku home") : "Connected";
  $("#tvNow").textContent = now;
}

/* ---------------- app tiles ---------------- */
const esc = (s) => String(s).replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));

function hueFor(str) {
  let h = 0;
  for (const c of str) h = (h * 31 + c.charCodeAt(0)) % 360;
  return h;
}

function iconHTML(app) {
  const src = "/api/icon/" + encodeURIComponent(app.id);
  return `<span class="icon" style="--h:${hueFor(app.name)}">
      <img class="bg" src="${src}" alt="" aria-hidden="true">
      <img class="fg" src="${src}" alt="" loading="lazy">
    </span>`;
}

function useLetterFallback(iconEl, app) {
  iconEl.innerHTML = `<span class="letter">${esc((app.name || "?").trim()[0] || "?")}</span>`;
  const h = hueFor(app.name);
  iconEl.style.background = `linear-gradient(135deg, hsl(${h} 65% 52%), hsl(${(h + 40) % 360} 70% 38%))`;
}

function makeTile(app) {
  const el = document.createElement("button");
  el.className = "app";
  el.dataset.id = app.id;
  el.setAttribute("aria-label", app.name);
  el.innerHTML = iconHTML(app) + `<span class="label">${esc(app.name)}</span>`;
  const iconEl = $(".icon", el);
  $(".fg", el).addEventListener("error", () => useLetterFallback(iconEl, app), { once: true });
  if (state.hidden.includes(app.id)) el.classList.add("is-hidden");
  if (state.active && state.active.id === app.id) el.classList.add("active");
  bindTile(el, app);
  return el;
}

/** Tap = launch, long-press = menu, drag = scroll (ignored). */
function bindTile(el, app) {
  let timer, startX, startY, longPressed, moved;
  el.addEventListener("pointerdown", (e) => {
    if (e.button > 0) return;
    longPressed = false;
    moved = false;
    startX = e.clientX;
    startY = e.clientY;
    el.classList.add("pressed");
    timer = setTimeout(() => {
      longPressed = true;
      el.classList.remove("pressed");
      buzz(18);
      openAppSheet(app);
    }, 480);
  });
  el.addEventListener("pointermove", (e) => {
    if (Math.abs(e.clientX - startX) > 10 || Math.abs(e.clientY - startY) > 10) {
      moved = true;
      clearTimeout(timer);
      el.classList.remove("pressed");
    }
  });
  const end = (launch) => {
    clearTimeout(timer);
    el.classList.remove("pressed");
    if (launch && !longPressed && !moved) launchApp(app, el);
  };
  el.addEventListener("pointerup", () => end(true));
  el.addEventListener("pointercancel", () => end(false));
  el.addEventListener("pointerleave", () => end(false));
  el.addEventListener("contextmenu", (e) => e.preventDefault());
}

async function launchApp(app, el) {
  buzz(12);
  if (el) {
    el.classList.remove("launching");
    void el.offsetWidth;
    el.classList.add("launching");
  }
  try {
    await post("launch/" + encodeURIComponent(app.id));
    setConnected(true);
    state.active = { id: app.id, name: app.name };
    renderActive();
    setTimeout(pollActive, 2500);
  } catch (err) {
    reportError(err);
  }
}

/* ---------------- grid + dock ---------------- */
const appById = (id) => state.apps.find((a) => a.id === id);

function renderApps() {
  const grid = $("#grid");
  grid.innerHTML = "";
  const docked = new Set(state.dock);
  const list = state.apps.filter(
    (a) => !docked.has(a.id) && (state.showHidden || !state.hidden.includes(a.id))
  );
  list.forEach((app) => grid.appendChild(makeTile(app)));
  $("#gridEmpty").classList.toggle("hidden", state.apps.length > 0);
  $("#gridEmpty").textContent = state.configured
    ? "No apps found on this TV yet."
    : "Connect to your TV to see its apps.";

  const dock = $("#dock");
  dock.innerHTML = "";
  const dockApps = state.dock.map(appById).filter(Boolean);
  if (dockApps.length === 0) {
    dock.innerHTML = '<div class="dock-hint">Long-press an app to pin it here</div>';
  } else {
    dockApps.forEach((app) => dock.appendChild(makeTile(app)));
  }
}

function renderActive() {
  $$(".app").forEach((el) => el.classList.toggle("active", !!state.active && el.dataset.id === state.active.id));
  renderStatus();
}

function saveLayout() {
  post("layout", { dock: state.dock, order: state.order, hidden: state.hidden }).catch(reportError);
}

/* ---------------- long-press sheet ---------------- */
function openSheet(id) {
  $("#scrim").classList.add("show");
  $("#" + id).classList.add("show");
}
function closeSheets() {
  $("#scrim").classList.remove("show");
  $$(".sheet").forEach((s) => s.classList.remove("show"));
  $("#kbInput").blur();
}
$("#scrim").addEventListener("click", closeSheets);

function moveApp(app, dir) {
  // Move among the apps currently visible in the grid
  const docked = new Set(state.dock);
  const visible = state.apps.filter((a) => !docked.has(a.id) && (state.showHidden || !state.hidden.includes(a.id)));
  const vi = visible.findIndex((a) => a.id === app.id);
  const neighbour = visible[vi + dir];
  if (!neighbour) return;
  const i = state.apps.indexOf(app);
  const j = state.apps.indexOf(neighbour);
  [state.apps[i], state.apps[j]] = [state.apps[j], state.apps[i]];
  state.order = state.apps.map((a) => a.id);
  saveLayout();
  renderApps();
}

function openAppSheet(app) {
  const inDock = state.dock.includes(app.id);
  const isHidden = state.hidden.includes(app.id);
  const dockFull = state.dock.length >= 4;

  $("#sheetIcon").innerHTML = iconHTML(app);
  $(".fg", $("#sheetIcon")).addEventListener("error", () => useLetterFallback($("#sheetIcon .icon"), app), { once: true });
  $("#sheetTitle").textContent = app.name;

  const actions = [
    { icon: "play", label: "Open on TV", run: () => launchApp(app) },
    inDock
      ? { icon: "unpin", label: "Remove from dock", run: () => { state.dock = state.dock.filter((x) => x !== app.id); saveLayout(); renderApps(); } }
      : { icon: "pin", label: dockFull ? "Dock is full (4 max)" : "Pin to dock", disabled: dockFull,
          run: () => { state.dock.push(app.id); state.hidden = state.hidden.filter((x) => x !== app.id); saveLayout(); renderApps(); } },
  ];
  if (!inDock) {
    actions.push(
      { icon: "left", label: "Move earlier", run: () => moveApp(app, -1) },
      { icon: "right", label: "Move later", run: () => moveApp(app, 1) },
      isHidden
        ? { icon: "eye", label: "Unhide", run: () => { state.hidden = state.hidden.filter((x) => x !== app.id); saveLayout(); renderApps(); } }
        : { icon: "eyeoff", label: "Hide from grid", danger: true, run: () => { state.hidden.push(app.id); saveLayout(); renderApps(); toast(`${app.name} hidden. Turn on "Show hidden apps" in settings to get it back.`); } }
    );
  }

  if (NATIVE && window.HubNative.canPinShortcuts()) {
    actions.splice(1, 0, {
      icon: "home", label: "Add to phone home screen",
      run: () => window.HubNative.pinShortcut(app.id, app.name),
    });
  }

  const box = $("#sheetActions");
  box.innerHTML = "";
  actions.forEach((a) => {
    const b = document.createElement("button");
    b.className = "action" + (a.danger ? " danger" : "");
    b.innerHTML = svg(a.icon) + `<span>${esc(a.label)}</span>`;
    if (a.disabled) b.disabled = true;
    b.addEventListener("click", () => { buzz(); closeSheets(); a.run(); });
    box.appendChild(b);
  });
  openSheet("appSheet");
}

/* ---------------- keyboard ---------------- */
let kbLast = "";
let kbQueue = Promise.resolve();
const enqueue = (fn) => { kbQueue = kbQueue.then(fn).catch(reportError); };

async function backspaces(n) {
  for (let i = 0; i < Math.min(n, 80); i++) await post("key/Backspace");
}

$("#kbBtn").addEventListener("click", () => {
  kbLast = "";
  $("#kbInput").value = "";
  openSheet("kbSheet");
  setTimeout(() => $("#kbInput").focus(), 250);
});
bindPress($("#kbBtn"), () => {});

$("#kbInput").addEventListener("input", (e) => {
  const now = e.target.value;
  const before = kbLast;
  kbLast = now;
  if (now.startsWith(before)) {
    const added = now.slice(before.length);
    if (added) enqueue(() => post("text", { text: added }));
  } else if (before.startsWith(now)) {
    enqueue(() => backspaces(before.length - now.length));
  } else {
    // Autocorrect replaced a word: find the common start and redo the rest
    let k = 0;
    while (k < now.length && k < before.length && now[k] === before[k]) k++;
    enqueue(async () => {
      await backspaces(before.length - k);
      if (now.slice(k)) await post("text", { text: now.slice(k) });
    });
  }
});
$("#kbInput").addEventListener("keydown", (e) => {
  if (e.key === "Enter") { e.preventDefault(); enqueue(() => post("key/Enter")); }
});
$("#kbEnter").addEventListener("click", () => { buzz(); enqueue(() => post("key/Enter")); });
$("#kbClear").addEventListener("click", () => {
  buzz();
  const n = kbLast.length;
  kbLast = "";
  $("#kbInput").value = "";
  enqueue(() => backspaces(n));
  $("#kbInput").focus();
});
$("#kbDone").addEventListener("click", closeSheets);

/* ---------------- settings ---------------- */
function openSettings(title = "Settings") {
  $("#settingsTitle").textContent = title;
  renderCurrentDevice();
  $("#settings").classList.add("show");
}
function closeSettings() { $("#settings").classList.remove("show"); }

$("#settingsBtn").addEventListener("click", () => { buzz(); openSettings(); });
$("#tvChip").addEventListener("click", () => { buzz(); openSettings(); });
$("#settingsClose").addEventListener("click", closeSettings);

function renderCurrentDevice() {
  const box = $("#currentDevice");
  if (!state.configured) {
    box.innerHTML = `${svg("tv")}<div class="meta"><b>No TV selected</b><small>Scan below or type its IP address</small></div>`;
  } else {
    const d = state.device || {};
    const status = state.connected === false ? "Not responding" : (d.model ? d.model : "Connected");
    box.innerHTML = `${svg("tv")}<div class="meta"><b>${esc(d.name || state.deviceName || "Roku")}</b><small>${esc(status)}${d.ip ? " · " + esc(d.ip) : ""}</small></div>`;
  }
}

async function scan() {
  const btn = $("#scanBtn");
  const list = $("#deviceList");
  btn.disabled = true;
  btn.innerHTML = '<span class="spinner"></span> Scanning…';
  list.innerHTML = "";
  try {
    const { devices } = await api("discover");
    if (!devices.length) {
      list.innerHTML = `<p class="hint">No Roku found. Make sure the TV is on and on the same Wi-Fi as your ${NATIVE ? "phone" : "PC"}, or type its IP below.</p>`;
    }
    devices.forEach((d) => {
      const b = document.createElement("button");
      b.className = "device-item";
      b.innerHTML = `<span><b>${esc(d.name)}</b><small>${esc(d.model || "Roku")} · ${esc(d.ip)}</small></span><span class="use">Use</span>`;
      b.addEventListener("click", () => connect(d.ip));
      list.appendChild(b);
    });
  } catch (err) {
    toast(err.message, true);
  } finally {
    btn.disabled = false;
    btn.innerHTML = svg("search") + " Scan for TVs";
  }
}
$("#scanBtn").addEventListener("click", () => { buzz(); scan(); });

async function connect(ip) {
  try {
    const { device } = await post("device", { ip });
    toast("Connected to " + device.name);
    $("#deviceList").innerHTML = "";
    $("#ipInput").value = "";
    await loadAll();
    closeSettings();
  } catch (err) {
    toast(err.message, true);
  }
}
$("#ipBtn").addEventListener("click", () => {
  const ip = $("#ipInput").value.trim();
  if (ip) connect(ip);
});
$("#ipInput").addEventListener("keydown", (e) => { if (e.key === "Enter") $("#ipBtn").click(); });

$("#showHidden").addEventListener("change", (e) => {
  state.showHidden = e.target.checked;
  renderApps();
});
$("#refreshApps").addEventListener("click", async () => {
  buzz();
  await loadApps();
  toast("App list refreshed");
});
$("#resetLayout").addEventListener("click", () => {
  if (!confirm("Reset the dock, app order and hidden apps?")) return;
  state.dock = [];
  state.order = [];
  state.hidden = [];
  saveLayout();
  loadApps();
  toast("Layout reset");
});

if (NATIVE) {
  const vk = $("#volumeKeys");
  vk.checked = window.HubNative.getVolumeKeys();
  vk.addEventListener("change", () => window.HubNative.setVolumeKeys(vk.checked));
}

if (NATIVE && window.HubNative.getBudsPrompt) {
  const bp = $("#budsPrompt");
  bp.checked = window.HubNative.getBudsPrompt();
  bp.addEventListener("change", () => window.HubNative.setBudsPrompt(bp.checked));
  $("#budsTest").addEventListener("click", () => { buzz(); window.HubNative.testBudsPrompt(); });
} else if (NATIVE) {
  $("#budsPrompt").closest(".card").classList.add("hidden");   // older app version
}

/* Android back button: close whatever is open first */
window.hubBack = () => {
  if ($("#settings").classList.contains("show")) { closeSettings(); return true; }
  if ($(".sheet.show")) { closeSheets(); return true; }
  if (state.view !== "apps") { setView("apps"); return true; }
  return false;
};
window.hubResume = () => { if (state.configured) { loadApps(); pollActive(); } };

/* ---------------- updates (Android app) ---------------- */
let bannerAction = null;
function showBanner(text, button, action) {
  $("#bannerText").textContent = text;
  $("#bannerBtn").textContent = button;
  bannerAction = action;
  $("#banner").classList.add("show");
}
const hideBanner = () => $("#banner").classList.remove("show");
$("#bannerBtn").addEventListener("click", () => { buzz(); hideBanner(); if (bannerAction) bannerAction(); });
$("#bannerClose").addEventListener("click", hideBanner);

/* Called by the app when it has news about updates */
window.hubNotify = (type, data) => {
  if (type === "web-ready") showBanner("An update is ready.", "Reload", () => window.HubNative.reload());
  else if (type === "app-update") showBanner(`App update ${data} is available.`, "Install", () => {
    toast("Downloading update…");
    window.HubNative.installAppUpdate();
  });
  else if (type === "up-to-date") toast("You're up to date");
  else if (type === "update-error") toast(data, true);
  else if (type === "buds") {
    $("#budsPrompt").checked = data === "on";
    if (data === "denied") toast("Allow Bluetooth and notifications for Universal Hub to use this.", true);
    else if (data === "tv-off") toast("The TV is off, so there's nothing to listen to.");
    else if (data === "on") toast("Earbuds prompt is on");
  }
  renderVersions();
};

function renderVersions() {
  if (!NATIVE) return;
  try {
    const v = JSON.parse(window.HubNative.versions());
    $("#versionInfo").textContent = `App ${v.app} · Interface v${v.web}` +
      (v.updates ? "" : " · updates not set up in this build");
  } catch {}
}
if (NATIVE) {
  renderVersions();
  $("#checkUpdates").addEventListener("click", () => {
    buzz();
    toast("Checking…");
    window.HubNative.checkUpdates();
  });
}

/* ---------------- loading + polling ---------------- */
async function loadApps() {
  if (!state.configured) { state.apps = []; renderApps(); return; }
  try {
    const { apps } = await api("apps");
    state.apps = apps;
    setConnected(true);
  } catch (err) {
    reportError(err);
  }
  renderApps();
}

async function pollActive() {
  if (!state.configured || document.hidden) return;
  try {
    const { active } = await api("active");
    const changed = (active && active.id) !== (state.active && state.active.id);
    state.active = active;
    setConnected(true);
    if (changed) renderActive(); else renderStatus();
  } catch {
    setConnected(false);
    renderStatus();
  }
}

async function loadAll() {
  try {
    const s = await api("state");
    state.configured = s.configured;
    state.device = s.device;
    state.deviceName = s.device_name;
    state.dock = s.dock || [];
    state.order = s.order || [];
    state.hidden = s.hidden || [];
    setConnected(s.configured ? !s.error : null);
    if (s.error) toast(s.error, true);
  } catch (err) {
    toast(err.message, true);
    setConnected(false);
  }
  renderStatus();
  await loadApps();
  pollActive();
  if (!state.configured) {
    openSettings("Let's find your TV");
    scan();
  }
}

setInterval(pollActive, 3000);
document.addEventListener("visibilitychange", () => { if (!document.hidden) pollActive(); });

/* ---------------- start ---------------- */
paintIcons();
try {
  const saved = localStorage.getItem("hub.view");
  setView(["remote", "anime"].includes(saved) ? saved : "apps");
} catch { setView("apps"); }
loadAll();

if (NATIVE) window.HubNative.ready();   // tells the app this version of the UI started fine
