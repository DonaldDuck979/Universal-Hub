/* Universal Hub - anime tracker (Crunchyroll watch history -> personal log)
 *
 * Lives in the UI on purpose: if Crunchyroll changes something, a UI update
 * (no reinstall) fixes it. The Android app only provides:
 *   HubNative.crFetch(id, url, optionsJson) -> window.__crReply(id, status, text)
 *   HubNative.crLogin(), crLogout(), crLoggedIn(), loadData(key), saveData(key, json)
 */
"use strict";
(() => {
  const CR = "https://www.crunchyroll.com";
  const DEFAULT_CLIENT_ID = "noaihdevm_6iyg0a8l0q";   // the website's own public client id (refreshed from the site when possible)
  const SYNC_EVERY_MS = 30 * 60 * 1000;
  const STORE_KEY = "anime";

  // In the Android app this talks to Crunchyroll; in a browser it's off (or a test mock).
  const bridge = (typeof window.HubNative !== "undefined" && window.HubNative.crFetch)
    ? window.HubNative : (window.__mockHub || null);

  const A = {
    data: { version: 1, shows: {}, lastSync: 0, lastPlayed: "" },
    q: "",
    tag: null,
    syncing: false,
    openId: null,
    tagFor: null,
  };

  /* ---------------- storage ---------------- */
  function load() {
    try {
      const raw = bridge ? bridge.loadData(STORE_KEY) : localStorage.getItem("hub.anime");
      if (raw) Object.assign(A.data, JSON.parse(raw));
    } catch {}
  }
  function save() {
    const json = JSON.stringify(A.data);
    try { bridge ? bridge.saveData(STORE_KEY, json) : localStorage.setItem("hub.anime", json); } catch {}
  }
  const pref = (k, v) => {
    try {
      if (v === undefined) return localStorage.getItem("hub.cr." + k);
      localStorage.setItem("hub.cr." + k, v);
    } catch {}
    return null;
  };

  /* ---------------- requests through the Crunchyroll tab ---------------- */
  const pending = new Map();
  let seq = 0;
  window.__crReply = (id, status, text) => {
    const done = pending.get(id);
    pending.delete(id);
    if (done) done({ status, text });
  };
  function crFetch(url, options = {}) {
    return new Promise((resolve, reject) => {
      const id = ++seq;
      const timer = setTimeout(() => { pending.delete(id); reject(new Error("Crunchyroll didn't answer.")); }, 30000);
      pending.set(id, (r) => { clearTimeout(timer); resolve(r); });
      bridge.crFetch(id, url, JSON.stringify(options));
    });
  }
  const json = (t) => { try { return JSON.parse(t); } catch { return null; } };

  function deviceId() {
    let id = pref("device");
    if (!id) {
      id = ([1e7] + -1e3 + -4e3 + -8e3 + -1e11).replace(/[018]/g, (c) =>
        (c ^ (Math.random() * 16) >> (c / 4)).toString(16));
      pref("device", id);
    }
    return id;
  }

  let auth = null;   // { token, expires, account }

  async function refreshClientId() {
    // The website publishes its client id in its page config; use it if it changed.
    const r = await crFetch(CR + "/", { headers: { Accept: "text/html" } });
    const m = /"accountAuthClientId"\s*:\s*"([^"]+)"/.exec(r.text || "");
    if (m) pref("client", m[1]);
    return m ? m[1] : null;
  }

  async function requestToken(clientId) {
    return crFetch(CR + "/auth/v1/token", {
      method: "POST",
      headers: {
        Authorization: "Basic " + btoa(clientId + ":"),
        "Content-Type": "application/x-www-form-urlencoded",
      },
      body: "grant_type=etp_rt_cookie&device_type=com.crunchyroll.static&device_id=" + deviceId(),
    });
  }

  async function getAuth() {
    if (auth && Date.now() < auth.expires) return auth;
    let r = await requestToken(pref("client") || DEFAULT_CLIENT_ID);
    if (r.status !== 200) {
      const fresh = await refreshClientId().catch(() => null);
      if (fresh) r = await requestToken(fresh);
    }
    const body = json(r.text);
    if (r.status === 400 || r.status === 401 || (body && /invalid|unauthorized/i.test(body.error || ""))) {
      throw Object.assign(new Error("Signed out of Crunchyroll. Sign in again in Settings."), { signin: true });
    }
    if (r.status !== 200 || !body || !body.access_token) {
      throw new Error(`Crunchyroll sign-in check failed (${r.status || "no connection"}).`);
    }
    let account = body.account_id;
    if (!account) {
      const me = await crFetch(CR + "/accounts/v1/me", { headers: { Authorization: "Bearer " + body.access_token } });
      account = (json(me.text) || {}).account_id;
    }
    auth = { token: body.access_token, expires: Date.now() + ((body.expires_in || 300) - 30) * 1000, account };
    return auth;
  }

  /* ---------------- sync ---------------- */
  const num = (v) => (typeof v === "number" && isFinite(v) ? v : (isFinite(parseFloat(v)) ? parseFloat(v) : null));

  function finished(item) {
    if (item.fully_watched) return true;
    const dur = num(item.panel && item.panel.episode_metadata && item.panel.episode_metadata.duration_ms);
    const head = num(item.playhead);
    return !!(dur && head && head * 1000 >= dur * 0.9);
  }

  async function fetchHistory(stopAt) {
    const { token, account } = await getAuth();
    const items = [];
    for (let page = 1; page <= 40; page++) {
      const r = await crFetch(`${CR}/content/v2/${account}/watch-history?page_size=100&page=${page}&locale=en-US`,
        { headers: { Authorization: "Bearer " + token } });
      if (r.status === 401) { auth = null; throw new Error("Crunchyroll session expired, try again."); }
      if (r.status !== 200) throw new Error(`Couldn't load your watch history (${r.status || "no connection"}).`);
      const body = json(r.text) || {};
      const list = body.data || body.items || [];
      items.push(...list);
      const oldest = list.length ? list[list.length - 1].date_played || "" : "";
      if (list.length < 100 || (stopAt && oldest && oldest < stopAt)) break;
    }
    return items;
  }

  /**
   * Your logging rule:
   * - first time a season shows up, finishing episode N logs episodes 1..N
   * - after that, only newly finished episodes are added
   */
  function applyHistory(items) {
    const since = A.data.lastPlayed || "";
    const fresh = {};   // seriesId -> { info, seasons: {n: {title, eps:Set}}, last }
    let newest = since;

    for (const it of items) {
      const p = it.panel || {};
      const m = p.episode_metadata;
      if (!m || !m.series_id) continue;
      const played = it.date_played || "";
      if (played > newest) newest = played;
      if (since && played && played <= since) continue;   // already processed

      const ep = num(m.episode_number) ?? num(m.sequence_number) ?? num(m.episode);
      const sn = num(m.season_number) ?? 1;
      const entry = fresh[m.series_id] || (fresh[m.series_id] = { title: m.series_title, seasons: {}, last: null });
      if (!entry.last || played > entry.last.at) {
        entry.last = { s: sn, e: ep, title: p.title || "", at: played, done: finished(it) };
      }
      if (ep == null || !finished(it)) continue;
      const season = entry.seasons[sn] || (entry.seasons[sn] = { title: cleanSeason(m.season_title, sn), eps: new Set() });
      season.eps.add(ep);
    }

    let changed = 0;
    for (const [id, f] of Object.entries(fresh)) {
      const show = A.data.shows[id] || (A.data.shows[id] = {
        id, title: cleanTitle(f.title), tag: null, tagUser: false, cover: null, color: null,
        anilist: null, seasons: {}, last: null, added: new Date().toISOString(),
      });
      for (const [sn, s] of Object.entries(f.seasons)) {
        const have = show.seasons[sn] || (show.seasons[sn] = { title: s.title, eps: [] });
        const set = new Set(have.eps);
        if (set.size === 0) {
          const max = Math.max(...s.eps);
          if (Number.isInteger(max) && max > 0) for (let i = 1; i <= max; i++) set.add(i);
        }
        s.eps.forEach((e) => set.add(e));
        if (set.size !== have.eps.length) changed++;
        have.eps = [...set].sort((a, b) => a - b);
      }
      if (f.last && (!show.last || f.last.at > show.last.at)) show.last = f.last;
    }
    A.data.lastPlayed = newest;
    return changed;
  }

  const cleanTitle = (t) => String(t || "Unknown").trim();
  const cleanSeason = (t, n) => String(t || `Season ${n}`).replace(/\s*\((?:[^)]*Dub|[^)]*Sub)\)\s*$/i, "").trim();

  async function sync({ quiet = false } = {}) {
    if (!bridge || A.syncing) return;
    if (!bridge.crLoggedIn()) { render(); return; }
    A.syncing = true;
    render();
    try {
      // Look back a little before the last sync in case something finished late
      const stopAt = A.data.lastPlayed ? new Date(Date.parse(A.data.lastPlayed) - 3 * 864e5).toISOString() : "";
      const items = await fetchHistory(stopAt);
      const changed = applyHistory(items);
      A.data.lastSync = Date.now();
      save();
      if (!quiet) toast(changed ? `Logged new episodes in ${changed} season${changed > 1 ? "s" : ""}` : "Up to date");
      await fillTags();
    } catch (err) {
      if (!quiet || err.signin) toast(err.message, true);
    } finally {
      A.syncing = false;
      render();
    }
  }

  /* ---------------- 1-2 word genre tag (AniList) ---------------- */
  // First rule that matches wins. Tags need a decent AniList rank so passing mentions don't count.
  const RULES = [
    ["Isekai", (t) => t.has("Isekai")],
    ["Mecha", (t, g) => g.has("Mecha") || t.has("Real Robot") || t.has("Super Robot")],
    ["Science survival", (t) => (t.has("Chemistry") || t.has("Engineering")) && (t.has("Survival") || t.has("Post-Apocalyptic"))],
    ["Science", (t) => t.has("Chemistry") || t.has("Engineering") || t.has("Medicine") || t.has("Physics")],
    ["Idol", (t) => t.has("Idol")],
    ["Magical girl", (t, g) => g.has("Mahou Shoujo") || t.has("Magical Girl")],
    ["Sports", (t, g) => g.has("Sports")],
    ["Death game", (t) => t.has("Death Game") || t.has("Battle Royale")],
    ["Time loop", (t) => t.has("Time Loop") || t.has("Time Manipulation")],
    ["Survival", (t) => t.has("Survival") || t.has("Post-Apocalyptic")],
    ["Zombie", (t) => t.has("Zombie")],
    ["Vampire", (t) => t.has("Vampire")],
    ["Cultivation", (t) => t.has("Cultivation")],
    ["Cooking", (t) => t.has("Food") || t.has("Cooking")],
    ["Music", (t, g) => g.has("Music")],
    ["Detective", (t) => t.has("Detective")],
    ["Psychological", (t, g) => g.has("Psychological")],
    ["Mystery", (t, g) => g.has("Mystery")],
    ["Horror", (t, g) => g.has("Horror")],
    ["Superpower", (t) => t.has("Super Power")],
    ["Martial arts", (t) => t.has("Martial Arts")],
    ["Sci-fi", (t, g) => g.has("Sci-Fi")],
    ["Romance", (t, g) => g.has("Romance")],
    ["Slice of life", (t, g) => g.has("Slice of Life")],
    ["Comedy", (t, g) => g.has("Comedy")],
    ["Fantasy", (t, g) => g.has("Fantasy")],
    ["Action", (t, g) => g.has("Action")],
    ["Drama", (t, g) => g.has("Drama")],
  ];

  function pickTag(media) {
    const tags = new Set((media.tags || []).filter((x) => x.rank >= 60 && !x.isMediaSpoiler).map((x) => x.name));
    const genres = new Set(media.genres || []);
    for (const [label, test] of RULES) if (test(tags, genres)) return label;
    return "Anime";
  }

  async function anilist(title) {
    const query = `query($s:String){Media(search:$s,type:ANIME,sort:SEARCH_MATCH){id seasonYear
      coverImage{large color} genres tags{name rank isMediaSpoiler}}}`;
    const r = await fetch("https://graphql.anilist.co", {
      method: "POST",
      headers: { "Content-Type": "application/json", Accept: "application/json" },
      body: JSON.stringify({ query, variables: { s: title } }),
    });
    if (r.status === 429) throw new Error("rate");
    const body = await r.json();
    return body && body.data && body.data.Media;
  }

  async function fillTags() {
    const todo = Object.values(A.data.shows).filter((s) => !s.anilist && !s.anilistMiss);
    for (const show of todo) {
      try {
        const m = await anilist(show.title);
        if (m) {
          show.anilist = m.id;
          show.cover = m.coverImage && m.coverImage.large;
          show.color = m.coverImage && m.coverImage.color;
          show.year = m.seasonYear || null;
          if (!show.tagUser) show.tag = pickTag(m);
        } else {
          show.anilistMiss = true;
          if (!show.tagUser) show.tag = show.tag || "Anime";
        }
        save();
        render();
      } catch (e) {
        if (e.message === "rate") break;   // try the rest next sync
      }
      await new Promise((r) => setTimeout(r, 800));   // be gentle with AniList
    }
  }

  /* ---------------- rendering ---------------- */
  function ago(iso) {
    if (!iso) return "";
    const d = (Date.now() - Date.parse(iso)) / 1000;
    if (d < 3600) return Math.max(1, Math.round(d / 60)) + "m";
    if (d < 86400) return Math.round(d / 3600) + "h";
    if (d < 86400 * 30) return Math.round(d / 86400) + "d";
    if (d < 86400 * 365) return Math.round(d / 86400 / 30) + "mo";
    return Math.round(d / 86400 / 365) + "y";
  }

  const epCount = (s) => Object.values(s.seasons).reduce((n, x) => n + x.eps.length, 0);
  function latest(s) {
    const ns = Object.keys(s.seasons).map(Number).filter((n) => s.seasons[n].eps.length).sort((a, b) => a - b);
    if (!ns.length) return null;
    const sn = ns[ns.length - 1];
    const eps = s.seasons[sn].eps;
    return { s: sn, e: eps[eps.length - 1] };
  }
  const fmtEp = (e) => (Number.isInteger(e) ? e : e.toFixed(1));

  function coverHTML(s) {
    if (s.cover) return `<span class="cover"><img src="${esc(s.cover)}" alt="" loading="lazy"></span>`;
    const h = hueFor(s.title);
    return `<span class="cover" style="background:linear-gradient(135deg,hsl(${h} 55% 45%),hsl(${(h + 40) % 360} 60% 30%))">${esc(s.title[0] || "?")}</span>`;
  }

  function visibleShows() {
    const q = A.q.trim().toLowerCase();
    return Object.values(A.data.shows)
      .filter((s) => epCount(s) > 0)
      .filter((s) => !A.tag || s.tag === A.tag)
      .filter((s) => !q || s.title.toLowerCase().includes(q) || (s.tag || "").toLowerCase().includes(q))
      .sort((a, b) => ((b.last && b.last.at) || "").localeCompare((a.last && a.last.at) || ""));
  }

  function renderTags() {
    const counts = {};
    Object.values(A.data.shows).filter((s) => epCount(s) > 0)
      .forEach((s) => { const t = s.tag || "Anime"; counts[t] = (counts[t] || 0) + 1; });
    const tags = Object.keys(counts).sort((a, b) => counts[b] - counts[a] || a.localeCompare(b));
    if (A.tag && !counts[A.tag]) A.tag = null;
    const box = $("#animeTags");
    box.innerHTML = "";
    if (tags.length < 2) return;
    const add = (label, value, n) => {
      const b = document.createElement("button");
      b.className = "chip" + (A.tag === value ? " on" : "");
      b.innerHTML = esc(label) + (n != null ? `<small>${n}</small>` : "");
      b.addEventListener("click", () => { buzz(); A.tag = A.tag === value ? null : value; render(); });
      box.appendChild(b);
    };
    add("All", null);
    tags.forEach((t) => add(t, t, counts[t]));
  }

  function render() {
    const signedIn = !!bridge && bridge.crLoggedIn();
    $("#animeNative").classList.toggle("hidden", !!bridge);
    $("#animeConnect").classList.toggle("hidden", !bridge || signedIn);
    $("#animeSync").classList.toggle("spinning", A.syncing);
    $("#animeSync").classList.toggle("hidden", !bridge);

    const total = Object.values(A.data.shows).filter((s) => epCount(s) > 0).length;
    const eps = Object.values(A.data.shows).reduce((n, s) => n + epCount(s), 0);
    $("#animeStatus").textContent = !bridge ? "" : A.syncing ? "Syncing with Crunchyroll…"
      : total ? `${total} shows · ${eps} episodes${A.data.lastSync ? " · synced " + ago(new Date(A.data.lastSync).toISOString()) + " ago" : ""}`
      : signedIn ? "Nothing logged yet. Tap ↻ to sync." : "";

    renderTags();
    const list = $("#animeList");
    list.innerHTML = "";
    const shows = visibleShows();
    if (!shows.length && total) {
      list.innerHTML = '<p class="empty">No matches.</p>';
    }
    for (const s of shows) {
      const l = latest(s);
      const b = document.createElement("button");
      b.className = "anime-row";
      b.innerHTML = `${coverHTML(s)}
        <span class="show-main">
          <span class="show-title">${esc(s.title)}</span>
          <span class="show-meta">
            <span class="tag">${esc(s.tag || "…")}</span>
            ${l ? `<span>S${l.s} · E${fmtEp(l.e)}</span>` : ""}
            <span>${epCount(s)} ep${epCount(s) === 1 ? "" : "s"}</span>
          </span>
        </span>
        <span class="show-when">${ago(s.last && s.last.at)}</span>`;
      b.addEventListener("click", () => { buzz(); openDetail(s.id); });
      list.appendChild(b);
    }
    renderCrSettings();
  }

  function openDetail(id) {
    const s = A.data.shows[id];
    if (!s) return;
    A.openId = id;
    $("#adTitle").textContent = s.title;
    const l = latest(s);
    const seasons = Object.keys(s.seasons).map(Number).sort((a, b) => a - b)
      .filter((n) => s.seasons[n].eps.length);
    let html = `<div class="ad-hero">${coverHTML(s)}
      <div class="ad-facts">
        <button class="tag" id="adTag">${esc(s.tag || "Anime")} ✎</button>
        ${l ? `<span>Latest: <b>Season ${l.s}, Episode ${fmtEp(l.e)}</b></span>` : ""}
        <span><b>${epCount(s)}</b> episodes logged</span>
        ${s.last ? `<span>Last watched <b>${ago(s.last.at)} ago</b></span>` : ""}
        ${s.year ? `<span>Aired ${s.year}</span>` : ""}
      </div></div>`;
    for (const n of seasons) {
      const se = s.seasons[n];
      const max = Math.max(...se.eps.filter(Number.isInteger), 0);
      const seen = new Set(se.eps);
      let eps = "";
      for (let i = 1; i <= max; i++) {
        const isLatest = l && l.s === n && l.e === i;
        eps += `<span class="ep${seen.has(i) ? " seen" : ""}${isLatest ? " latest" : ""}">${i}</span>`;
      }
      se.eps.filter((e) => !Number.isInteger(e)).forEach((e) => { eps += `<span class="ep seen">${fmtEp(e)}</span>`; });
      html += `<section class="card season"><h3>Season ${n} <small>· ${se.eps.length} watched</small></h3>
        <div class="eps">${eps}</div></section>`;
    }
    html += `<button class="pill wide danger" id="adRemove">Remove from log</button>`;
    $("#adBody").innerHTML = html;
    $("#adTag").addEventListener("click", () => openTagPicker(id));
    $("#adRemove").addEventListener("click", () => {
      if (!confirm(`Remove ${s.title} from your log? It comes back if you watch it again.`)) return;
      delete A.data.shows[id];
      save();
      closeDetail();
      render();
    });
    $("#animeDetail").classList.add("show");
  }
  function closeDetail() {
    A.openId = null;
    $("#animeDetail").classList.remove("show");
  }
  $("#adClose").addEventListener("click", closeDetail);

  /* ---------------- tag picker ---------------- */
  function openTagPicker(id) {
    A.tagFor = id;
    const used = new Set(Object.values(A.data.shows).map((s) => s.tag).filter(Boolean));
    RULES.slice(0, 12).forEach(([l]) => used.add(l));
    const box = $("#tagChoices");
    box.innerHTML = "";
    [...used].sort().forEach((t) => {
      const b = document.createElement("button");
      b.className = "chip" + (A.data.shows[id].tag === t ? " on" : "");
      b.textContent = t;
      b.addEventListener("click", () => setTag(t));
      box.appendChild(b);
    });
    $("#tagInput").value = "";
    $("#tagSheet").classList.add("show");
    $("#scrim").classList.add("show", "top");
  }
  function setTag(tag, user = true) {
    const s = A.data.shows[A.tagFor];
    if (!s) return;
    s.tag = tag;
    s.tagUser = user;
    save();
    closeSheets();
    render();
    if (A.openId) openDetail(A.openId);
  }
  $("#tagSave").addEventListener("click", () => {
    const words = $("#tagInput").value.trim().split(/\s+/).filter(Boolean).slice(0, 2);
    if (!words.length) return;
    const t = words.join(" ");
    setTag(t.charAt(0).toUpperCase() + t.slice(1));
  });
  $("#tagInput").addEventListener("keydown", (e) => { if (e.key === "Enter") $("#tagSave").click(); });
  $("#tagAuto").addEventListener("click", () => {
    const s = A.data.shows[A.tagFor];
    if (!s) return;
    s.tagUser = false;
    s.anilist = null;
    s.anilistMiss = false;
    s.tag = null;
    save();
    closeSheets();
    render();
    fillTags().then(() => { if (A.openId) openDetail(A.openId); });
  });

  /* ---------------- settings card ---------------- */
  function renderCrSettings() {
    if (!bridge) return;
    const on = bridge.crLoggedIn();
    $("#crState").textContent = on ? "Connected. Finished episodes are logged automatically." : "Not connected";
    $("#crToggle").textContent = on ? "Sign out" : "Sign in";
  }
  $("#crToggle").addEventListener("click", () => {
    buzz();
    if (!bridge) return;
    if (bridge.crLoggedIn()) {
      if (!confirm("Sign out of Crunchyroll? Your anime log stays.")) return;
      bridge.crLogout();
      auth = null;
      setTimeout(render, 300);
    } else {
      bridge.crLogin();
    }
  });
  $("#animeLogin").addEventListener("click", () => { buzz(); bridge && bridge.crLogin(); });

  /* ---------------- wiring ---------------- */
  $("#animeSearch").addEventListener("input", (e) => { A.q = e.target.value; render(); });
  $("#animeSync").addEventListener("click", () => { buzz(); sync(); });

  document.addEventListener("hub:view", (e) => {
    if (e.detail === "anime") {
      render();
      if (Date.now() - A.data.lastSync > SYNC_EVERY_MS) sync({ quiet: true });
    }
  });

  const prevNotify = window.hubNotify;
  window.hubNotify = (type, data) => {
    if (type === "cr-login") {
      auth = null;
      render();
      if (data === "ok") { toast("Crunchyroll connected"); sync(); }
      return;
    }
    if (prevNotify) prevNotify(type, data);
  };

  const prevBack = window.hubBack;
  window.hubBack = () => {
    if ($("#animeDetail").classList.contains("show")) { closeDetail(); return true; }
    return prevBack ? prevBack() : false;
  };

  const prevResume = window.hubResume;
  window.hubResume = () => {
    if (prevResume) prevResume();
    if (state.view === "anime" && Date.now() - A.data.lastSync > SYNC_EVERY_MS) sync({ quiet: true });
  };

  paintIcons();
  load();
  render();
  if (state.view === "anime" && Date.now() - A.data.lastSync > SYNC_EVERY_MS) sync({ quiet: true });

  // for tests
  window.__anime = { A, applyHistory, pickTag, render, sync };
})();
