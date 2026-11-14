/* Bobine — l'application : page d'accueil (démo en direct) et studio (blocs, lecteur, timeline, voix, export). */
(function (B) {
  'use strict';
  const En = B.Engine, Dir = B.Director, AK = B.AudioKit, AI = B.AI, Store = B.Store;
  const $ = (s, r) => (r || document).querySelector(s);
  const $$ = (s, r) => Array.from((r || document).querySelectorAll(s));
  const clamp = En.clamp;
  const COLORS = ['var(--b1)', 'var(--b2)', 'var(--b3)', 'var(--b4)', 'var(--b5)', 'var(--b6)'];
  const HOSTED = !!window.claude;
  const reduceMotion = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;

  const tc = (t) => {
    t = Math.max(0, t);
    const m = Math.floor(t / 60), s = t - m * 60;
    return String(m).padStart(2, '0') + ':' + s.toFixed(1).padStart(4, '0');
  };
  const dureeLisible = (t) => (t >= 60 ? Math.floor(t / 60) + ' min ' + String(Math.round(t % 60)).padStart(2, '0') : t.toFixed(1).replace('.', ',') + ' s');
  const uid = () => 'b' + Math.random().toString(36).slice(2, 9);
  const slug = (s) => (s || 'video').toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '').replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '').slice(0, 48) || 'video';
  const esc = (s) => String(s).replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));

  /* ---------- État ---------- */
  const S = {
    p: null,        /* projet : { id, name, example, format, theme, transition, captions, blocks[] } */
    voice: null,    /* { buffer, cuts, wav } : la voix nettoyée, commune aux blocs */
    takes: {},      /* id de bloc -> { buffer, wav } : prises enregistrées bloc par bloc */
    assets: {},     /* nom -> { img, w, h, blob, url } */
    sel: 0,
    t: 0,
    playing: false,
    clock: null,
    nodes: [],
    tl: null,
    studioReady: false,
    saved: 'exemple',
    batch: null,
  };

  function toast(msg, opt) {
    opt = opt || {};
    const el = document.createElement('div');
    el.className = 'toast' + (opt.error ? ' erreur' : '');
    el.textContent = msg;
    if (opt.action) {
      const b = document.createElement('button');
      b.type = 'button';
      b.className = 'btn btn-sm btn-ghost';
      b.style.cssText = 'margin-left:12px;color:inherit;border-color:currentColor;pointer-events:auto';
      b.textContent = opt.action.label;
      b.onclick = () => { opt.action.fn(); el.remove(); };
      el.appendChild(b);
    }
    $('#toasts').appendChild(el);
    setTimeout(() => el.remove(), opt.action ? 8000 : 5200);
  }

  /* ---------- Projet ---------- */
  const fmt = () => En.FORMATS[S.p.format] || En.FORMATS['16:9'];
  const theme = () => En.THEMES[S.p.theme] || En.THEMES.minuit;
  const assetList = () => Object.keys(S.assets).map((name) => ({ name, w: S.assets[name].w, h: S.assets[name].h }));

  function draftScene(i) {
    const b = S.p.blocks[i], f = fmt();
    const raw = Dir.draft({ text: b.text, desc: b.desc, index: i, total: S.p.blocks.length, w: f.w, h: f.h, dur: b.dur });
    return En.sanitizeScene(raw, f.w, f.h, b.dur);
  }
  function makeBlock(text) {
    return { id: uid(), text: text || '', desc: '', dur: Dir.estimateDur(text || ''), scene: null, src: 'local', clip: null, fmt: S.p ? S.p.format : '16:9' };
  }
  function redraft(i) {
    const b = S.p.blocks[i];
    b.scene = draftScene(i);
    b.src = 'local';
    b.fmt = S.p.format;
  }
  function audioOf(b) {
    if (!b.clip) return null;
    if (b.clip.src === 'take') return S.takes[b.id] ? { buffer: S.takes[b.id].buffer, s: b.clip.s, e: b.clip.e } : null;
    return S.voice ? { buffer: S.voice.buffer, s: b.clip.s, e: b.clip.e } : null;
  }

  /** Montage courant : blocs avec leur instant de départ. Recalculé après chaque modification. */
  function timeline() {
    if (S.tl) return S.tl;
    let start = 0, hasAudio = false;
    const blocks = S.p.blocks.map((b) => {
      const audio = audioOf(b);
      if (audio) hasAudio = true;
      const o = { scene: b.scene, start, dur: b.dur, text: b.text, audio };
      start += b.dur;
      return o;
    });
    S.tl = { blocks, total: start, hasAudio, transition: S.p.transition, captions: S.p.captions };
    return S.tl;
  }
  const blockAt = (t) => {
    const tl = timeline();
    for (let i = 0; i < tl.blocks.length; i++) if (t < tl.blocks[i].start + tl.blocks[i].dur) return i;
    return tl.blocks.length - 1;
  };

  /** À appeler après toute modification du projet. */
  function changed(o) {
    o = o || {};
    S.tl = null;
    if (S.p.example && !o.keepExample) {
      S.p.example = false;
      S.p.id = uid();
      if (/^Exemple/.test(S.p.name)) { S.p.name = 'Ma vidéo'; $('#p-nom').value = S.p.name; }
    }
    const total = timeline().total;
    if (S.t > total) S.t = Math.max(0, total - 0.01);
    if (S.playing && !o.keepPlaying) pause();
    if (o.list !== false) renderBlocks();
    renderTl();
    drawFrame();
    updateTransport();
    if (!o.noSave) scheduleSave();
  }

  /* ---------- Sauvegarde ---------- */
  let saveTimer = 0;
  function scheduleSave() {
    if (S.p.example) return setSaved('exemple');
    setSaved('attente');
    clearTimeout(saveTimer);
    saveTimer = setTimeout(save, 900);
  }
  function setSaved(state) {
    S.saved = state;
    $('#p-save').textContent = { exemple: 'Exemple, non enregistré', attente: 'Modifié…', ok: 'Enregistré dans ce navigateur', ko: 'Non enregistré (stockage indisponible)' }[state] || '';
  }
  async function save() {
    const p = S.p;
    const data = {
      v: 1,
      project: { id: p.id, name: p.name, format: p.format, theme: p.theme, transition: p.transition, captions: p.captions,
        blocks: p.blocks.map((b) => ({ id: b.id, text: b.text, desc: b.desc, dur: b.dur, durManual: !!b.durManual, scene: b.scene, src: b.src, clip: b.clip, fmt: b.fmt })) },
      voice: null, takes: {}, assets: [],
    };
    try {
      if (S.voice) data.voice = { wav: S.voice.wav || (S.voice.wav = AK.toWav(S.voice.buffer)), cuts: S.voice.cuts };
      for (const b of p.blocks) if (b.clip && b.clip.src === 'take' && S.takes[b.id]) data.takes[b.id] = S.takes[b.id].wav || (S.takes[b.id].wav = AK.toWav(S.takes[b.id].buffer));
      data.assets = Object.keys(S.assets).map((name) => ({ name, blob: S.assets[name].blob }));
    } catch (e) { /* on enregistre au moins le texte et les scènes */ }
    setSaved((await Store.save(data)) ? 'ok' : 'ko');
  }
  async function restore() {
    const data = await Store.load();
    if (!data || !data.project || !Array.isArray(data.project.blocks) || !data.project.blocks.length) return false;
    const p = data.project;
    const f = En.FORMATS[p.format] || En.FORMATS['16:9'];
    S.p = { id: p.id || uid(), name: p.name || 'Ma vidéo', example: false, format: En.FORMATS[p.format] ? p.format : '16:9', theme: En.THEMES[p.theme] ? p.theme : 'minuit', transition: ['cut', 'fade', 'slide'].includes(p.transition) ? p.transition : 'cut', captions: !!p.captions, blocks: [] };
    for (const b of p.blocks) {
      const nb = { id: b.id || uid(), text: String(b.text || ''), desc: String(b.desc || ''), dur: clamp(+b.dur || 2, 0.3, 120), durManual: !!b.durManual, scene: null, src: b.src || 'local', clip: b.clip || null, fmt: b.fmt || p.format };
      try { nb.scene = En.sanitizeScene(b.scene, f.w, f.h, nb.dur); } catch (e) { nb.scene = null; }
      S.p.blocks.push(nb);
    }
    S.p.blocks.forEach((b, i) => { if (!b.scene) redraft(i); });
    try {
      if (data.voice && data.voice.wav) S.voice = { buffer: await AK.decode(data.voice.wav), cuts: data.voice.cuts || [], wav: data.voice.wav };
      for (const id in data.takes || {}) S.takes[id] = { buffer: await AK.decode(data.takes[id]), wav: data.takes[id] };
      for (const a of data.assets || []) await addAsset(a.blob, a.name, true);
    } catch (e) { /* voix illisible : le projet reste utilisable sans */ }
    for (const b of S.p.blocks) if (b.clip && !audioOf(b)) { b.clip = null; if (!b.durManual) b.dur = Dir.estimateDur(b.text); }
    setSaved('ok');
    return true;
  }

  /* ---------- Lecteur ---------- */
  const canvas = $('#scene-canvas');
  const ctx = canvas.getContext('2d');

  function drawFrame() {
    if (!S.studioReady) return;
    /* À l'arrêt sur un bloc qu'on vient de choisir, on montre son image la plus parlante plutôt que sa première image, souvent vide. */
    let shown = S.t;
    if (S.poster && !S.playing) { const pb = timeline().blocks[S.sel]; if (pb) shown = pb.start + pb.dur * 0.72; }
    const i = En.renderTimeline(ctx, timeline(), shown, { W: canvas.width, H: canvas.height, theme: theme(), assets: S.assets });
    if (i !== drawFrame.last) {
      drawFrame.last = i;
      $$('.tl-bloc').forEach((el, k) => el.setAttribute('aria-current', k === i ? 'true' : 'false'));
      const b = S.p.blocks[i];
      $('#t-info').textContent = b ? 'Bloc ' + (i + 1) + (b.desc ? ' — ' + b.desc : '') : '';
    }
    const total = timeline().total || 1;
    $('#tl-tete').style.left = (S.t / total) * 100 + '%';
    $('#t-tc').textContent = tc(S.t) + ' / ' + tc(timeline().total);
  }
  function fitScreen() {
    if (!S.studioReady) return;
    const zone = $('#ecran-zone');
    const cs = getComputedStyle(zone);
    const aw = zone.clientWidth - parseFloat(cs.paddingLeft) - parseFloat(cs.paddingRight);
    const ah = zone.clientHeight - parseFloat(cs.paddingTop) - parseFloat(cs.paddingBottom);
    if (aw <= 10 || ah <= 10) return;
    const f = fmt(), r = f.w / f.h;
    let w = aw, h = aw / r;
    if (h > ah) { h = ah; w = ah * r; }
    const box = $('#ecran');
    box.style.width = Math.floor(w) + 'px';
    box.style.height = Math.floor(h) + 'px';
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    const k = Math.min(dpr, 1600 / Math.max(w, h));
    canvas.width = Math.max(2, Math.round(w * k));
    canvas.height = Math.max(2, Math.round(h * k));
    drawFrame.last = -2;
    drawFrame();
    drawWave();
  }
  function stopAudio() {
    for (const n of S.nodes) { try { n.stop(); } catch (e) {} try { n.disconnect(); } catch (e) {} }
    S.nodes = [];
  }
  function play() {
    const tl = timeline();
    if (!tl.blocks.length) return;
    if (S.t >= tl.total - 0.05) S.t = 0;
    const from = S.t;
    S.poster = false;
    let ac = null, t0 = 0;
    stopAudio();
    if (tl.hasAudio) {
      try {
        ac = AK.audioCtx();
        t0 = ac.currentTime + 0.06;
        for (const b of tl.blocks) {
          if (!b.audio || b.start + b.dur <= from) continue;
          const into = Math.max(0, from - b.start);
          const len = Math.min(b.dur, b.audio.e - b.audio.s) - into;
          if (len <= 0.01) continue;
          const node = ac.createBufferSource();
          node.buffer = b.audio.buffer;
          node.connect(ac.destination);
          node.start(t0 + Math.max(0, b.start - from), b.audio.s + into, len);
          S.nodes.push(node);
        }
      } catch (e) { ac = null; }
    }
    const p0 = performance.now();
    S.clock = ac ? () => from + Math.max(0, ac.currentTime - t0) : () => from + (performance.now() - p0) / 1000;
    S.playing = true;
    updateTransport();
    requestAnimationFrame(tick);
  }
  function pause() {
    S.playing = false;
    stopAudio();
    updateTransport();
  }
  function tick() {
    if (!S.playing) return;
    const total = timeline().total;
    S.t = S.clock();
    if (S.t >= total) {
      S.t = total;
      drawFrame();
      pause();
      return;
    }
    drawFrame();
    requestAnimationFrame(tick);
  }
  function seek(t) {
    const was = S.playing;
    if (was) pause();
    S.poster = false;
    S.t = clamp(t, 0, timeline().total);
    drawFrame();
    if (was) play();
  }
  function updateTransport() {
    $('#t-play-ic').setAttribute('href', S.playing ? '#i-pause' : '#i-play');
    $('#t-play').setAttribute('aria-label', S.playing ? 'Mettre en pause' : 'Lire');
  }

  /* ---------- Timeline ---------- */
  function boundaryKind(i) {
    /* frontière après le bloc i : 'voice' (on déplace la coupe dans la voix), 'dur' (on change la durée), ou null */
    const bl = S.p.blocks, a = bl[i], b = bl[i + 1];
    if (a.clip && a.clip.src === 'voice' && b && b.clip && b.clip.src === 'voice' && Math.abs(a.clip.e - b.clip.s) < 0.02) return 'voice';
    if (!a.clip) return 'dur';
    return null;
  }
  function renderTl() {
    if (!S.studioReady) return;
    const tl = timeline(), total = tl.total || 1;
    const root = $('#tl');
    root.style.setProperty('--n', tl.blocks.length);
    const regle = $('#tl-regle');
    regle.textContent = '';
    const step = [0.5, 1, 2, 5, 10, 15, 30, 60, 120].find((s) => total / s <= 12) || 300;
    for (let t = 0; t < total; t += step) {
      const sp = document.createElement('span');
      sp.style.left = (t / total) * 100 + '%';
      sp.textContent = t >= 60 ? Math.floor(t / 60) + ':' + String(Math.round(t % 60)).padStart(2, '0') : (Number.isInteger(t) ? t : t.toFixed(1)) + ' s';
      regle.appendChild(sp);
    }
    const piste = $('#tl-piste');
    piste.textContent = '';
    tl.blocks.forEach((b, i) => {
      const el = document.createElement('button');
      el.type = 'button';
      el.className = 'tl-bloc';
      el.dataset.i = i;
      el.style.cssText = `left:${(b.start / total) * 100}%;width:calc(${(b.dur / total) * 100}% - 2px);--c:${COLORS[i % 6]}`;
      el.title = 'Bloc ' + (i + 1) + ' — ' + b.dur.toFixed(1) + ' s';
      el.innerHTML = `<b>${i + 1}</b><span>${esc(b.text || S.p.blocks[i].desc || '')}</span>`;
      el.setAttribute('aria-label', 'Bloc ' + (i + 1));
      piste.appendChild(el);
      if (boundaryKind(i)) {
        const h = document.createElement('div');
        h.className = 'tl-poignee';
        h.dataset.i = i;
        h.style.left = ((b.start + b.dur) / total) * 100 + '%';
        h.title = 'Glisse pour déplacer la fin du bloc ' + (i + 1);
        piste.appendChild(h);
      }
    });
    drawFrame.last = -2;
    drawWave();
  }
  function drawWave() {
    const c = $('#tl-onde');
    const tl = timeline();
    if (!tl.hasAudio) { c.hidden = true; return; }
    c.hidden = false;
    const w = c.clientWidth;
    if (!w) return;
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    c.width = Math.round(w * dpr);
    c.height = Math.round(44 * dpr);
    const x = c.getContext('2d');
    const W = c.width, H = c.height, total = tl.total || 1;
    const bars = [];
    let max = 1e-6;
    tl.blocks.forEach((b) => {
      if (!b.audio) return;
      const data = b.audio.buffer.getChannelData(0), sr = b.audio.buffer.sampleRate;
      const x0 = (b.start / total) * W, x1 = ((b.start + Math.min(b.dur, b.audio.e - b.audio.s)) / total) * W;
      const n = Math.max(1, Math.floor((x1 - x0) / (3 * dpr)));
      const a = Math.round(b.audio.s * sr), len = Math.round((b.audio.e - b.audio.s) * sr);
      for (let k = 0; k < n; k++) {
        const i0 = a + Math.floor((k / n) * len), i1 = a + Math.floor(((k + 1) / n) * len);
        const stride = Math.max(1, Math.floor((i1 - i0) / 48));
        let m = 0;
        for (let j = i0; j < i1 && j < data.length; j += stride) { const v = Math.abs(data[j]); if (v > m) m = v; }
        if (m > max) max = m;
        bars.push([x0 + (k / n) * (x1 - x0), m]);
      }
    });
    x.fillStyle = getComputedStyle(document.documentElement).getPropertyValue('--ink-2').trim() || '#888';
    for (const [bx, m] of bars) {
      const h = Math.max(1.5 * dpr, (m / max) * (H - 8 * dpr));
      x.fillRect(bx, (H - h) / 2, 2 * dpr, h);
    }
  }
  function bindTl() {
    const root = $('#tl');
    let mode = null, startX = 0, moved = false, drag = null;
    const timeAt = (e) => {
      const r = root.getBoundingClientRect();
      return clamp((e.clientX - r.left) / r.width, 0, 1) * timeline().total;
    };
    root.addEventListener('pointerdown', (e) => {
      if (e.button) return;
      startX = e.clientX;
      moved = false;
      const h = e.target.closest('.tl-poignee');
      if (h) {
        const i = +h.dataset.i, bl = S.p.blocks;
        const r = root.getBoundingClientRect();
        drag = { i, kind: boundaryKind(i), pps: r.width / (timeline().total || 1), dur: bl[i].dur, split: bl[i].clip ? bl[i].clip.e : 0, el: h };
        mode = 'poignee';
        h.classList.add('actif');
        if (S.playing) pause();
      } else {
        mode = 'tete';
        seek(timeAt(e));
      }
      try { root.setPointerCapture(e.pointerId); } catch (err) {}
      e.preventDefault();
    });
    root.addEventListener('pointermove', (e) => {
      if (!mode) return;
      if (Math.abs(e.clientX - startX) > 3) moved = true;
      if (mode === 'tete') return seek(timeAt(e));
      const dt = (e.clientX - startX) / drag.pps;
      const bl = S.p.blocks, a = bl[drag.i], b = bl[drag.i + 1];
      if (drag.kind === 'dur') {
        a.dur = Math.round(clamp(drag.dur + dt, 0.5, 90) * 10) / 10;
        a.durManual = true;
      } else {
        let t = clamp(drag.split + dt, a.clip.s + 0.3, b.clip.e - 0.3);
        if (!e.altKey && S.voice) {
          const near = S.voice.cuts.reduce((best, c) => (Math.abs(c.t - t) < Math.abs(best - t) ? c.t : best), Infinity);
          if (Math.abs(near - t) < 0.14) t = near;
        }
        a.clip.e = t;
        b.clip.s = t;
        a.dur = a.clip.e - a.clip.s;
        b.dur = b.clip.e - b.clip.s;
      }
      S.tl = null;
      const tl = timeline(), total = tl.total || 1;
      $$('.tl-bloc').forEach((el, k) => { el.style.left = (tl.blocks[k].start / total) * 100 + '%'; el.style.width = `calc(${(tl.blocks[k].dur / total) * 100}% - 2px)`; });
      $$('.tl-poignee').forEach((el) => { const k = +el.dataset.i; el.style.left = ((tl.blocks[k].start + tl.blocks[k].dur) / total) * 100 + '%'; });
      S.t = Math.min(tl.blocks[drag.i].start + tl.blocks[drag.i].dur - 0.02, tl.total);
      drawFrame();
    });
    const end = (e) => {
      if (!mode) return;
      if (mode === 'poignee') {
        drag.el.classList.remove('actif');
        if (moved) changed();
      } else if (!moved) {
        const el = document.elementFromPoint(e.clientX, e.clientY);
        const blk = el && el.closest && el.closest('.tl-bloc');
        if (blk) select(+blk.dataset.i, { noSeek: true, scroll: true });
      }
      mode = null;
      drag = null;
    };
    root.addEventListener('pointerup', end);
    root.addEventListener('pointercancel', end);
    root.addEventListener('keydown', (e) => {
      const blk = e.target.closest('.tl-bloc');
      if (blk && (e.key === 'Enter' || e.key === ' ')) { e.preventDefault(); select(+blk.dataset.i, { scroll: true }); }
    });
  }

  /* ---------- Liste des blocs ---------- */
  function badgeOf(b) {
    if (b.busy) return ['occupe', 'Claude compose…'];
    if (b.src === 'claude') return ['claude', 'Claude'];
    if (b.src === 'exemple') return ['', 'Exemple'];
    return ['', 'Brouillon'];
  }
  function thumbSize() {
    const f = fmt();
    return { w: 184, h: Math.round((184 * f.h) / f.w) };
  }
  function drawThumb(i) {
    const li = $('#blocs').children[i];
    const b = S.p.blocks[i];
    if (!li || !b || !b.scene) return;
    const c = $('.bloc-vignette', li);
    const x = c.getContext('2d');
    En.renderScene(x, b.scene, b.dur * 0.72, b.dur, { W: c.width, H: c.height, theme: theme(), assets: S.assets });
  }
  const autosize = (ta) => { ta.style.height = 'auto'; ta.style.height = ta.scrollHeight + 2 + 'px'; };

  function renderBlocks() {
    if (!S.studioReady) return;
    const ol = $('#blocs');
    const tl = timeline();
    const ts = thumbSize();
    const ai = AI.mode() !== 'local';
    ol.textContent = '';
    S.p.blocks.forEach((b, i) => {
      const li = document.createElement('li');
      const sel = i === S.sel;
      const [bc, bl] = badgeOf(b);
      li.className = 'bloc' + (sel ? ' sel' : '');
      li.style.setProperty('--c', COLORS[i % 6]);
      li.dataset.i = i;
      let html = `<button class="bloc-tete" type="button" data-act="sel" aria-expanded="${sel}"><span class="bloc-num">${i + 1}</span><span class="tc">${tc(tl.blocks[i].start)} · ${b.dur.toFixed(1)} s</span><span class="badge ${bc}">${bl}</span></button>
        <div class="bloc-corps"><canvas class="bloc-vignette" data-act="sel" width="${ts.w}" height="${ts.h}" aria-hidden="true"></canvas>
        <div class="bloc-textes"><textarea class="txt" rows="1" aria-label="Texte du bloc ${i + 1}" placeholder="Ce que dit la voix pendant ce bloc…"></textarea>${!sel && b.desc ? `<p class="bloc-apercu-desc">${esc(b.desc)}</p>` : ''}</div></div>`;
      if (sel) {
        const mismatch = b.fmt && b.fmt !== S.p.format && b.src !== 'local';
        const voiced = !!b.clip;
        html += `<div class="bloc-detail">
          <label><span>Animation à montrer</span><textarea class="desc" rows="2" placeholder="Une phrase suffit : « un compteur qui grimpe à 10 000, avec des confettis »"></textarea></label>
          <div class="bloc-ligne">
            ${b.busy ? '<button class="btn btn-soft btn-sm" type="button" data-act="stop"><svg class="ic" aria-hidden="true"><use href="#i-stop"/></svg>Arrêter</button>' : `<button class="btn btn-primary btn-sm" type="button" data-act="gen"><svg class="ic" aria-hidden="true"><use href="#i-wand"/></svg>${ai ? (b.src === 'claude' ? 'Régénérer' : 'Générer avec Claude') : 'Refaire le brouillon'}</button>`}
            ${voiced ? `<span class="bloc-note pousse">${b.clip.src === 'take' ? 'Prise enregistrée' : 'Calé sur la voix'} · ${b.dur.toFixed(1)} s</span>` : `<label class="bloc-duree pousse">Durée <input type="number" class="dur" step="0.1" min="0.5" max="90" value="${b.dur.toFixed(1)}" aria-label="Durée du bloc en secondes"> s</label>`}
          </div>
          ${ai && b.src === 'claude' && !b.busy ? '<div class="bloc-retour"><input type="text" class="retour" maxlength="300" placeholder="Un retour ? « plus gros », « le graphique à gauche »…" aria-label="Retour sur cette scène"><button class="btn btn-soft btn-sm" type="button" data-act="retour">Appliquer</button></div>' : ''}
          ${mismatch ? `<p class="bloc-note">Scène composée pour le ${esc(b.fmt)} : régénère-la pour l’adapter au ${esc(S.p.format)}.</p>` : ''}
          <div class="bloc-ligne">
            <button class="rond rond-sm" type="button" data-act="up" aria-label="Monter le bloc" title="Monter"${i === 0 ? ' disabled' : ''}><svg class="ic" aria-hidden="true"><use href="#i-up"/></svg></button>
            <button class="rond rond-sm" type="button" data-act="down" aria-label="Descendre le bloc" title="Descendre"${i === S.p.blocks.length - 1 ? ' disabled' : ''}><svg class="ic" aria-hidden="true"><use href="#i-down"/></svg></button>
            <button class="rond rond-sm" type="button" data-act="split" aria-label="Couper le bloc en deux" title="Couper en deux"><svg class="ic" aria-hidden="true"><use href="#i-split"/></svg></button>
            <button class="rond rond-sm" type="button" data-act="merge" aria-label="Fusionner avec le bloc suivant" title="Fusionner avec le suivant"${i === S.p.blocks.length - 1 ? ' disabled' : ''}><svg class="ic" aria-hidden="true"><use href="#i-merge"/></svg></button>
            ${AK.canRecord() ? '<button class="rond rond-sm" type="button" data-act="take" aria-label="Enregistrer la voix de ce bloc" title="Enregistrer la voix de ce bloc"><svg class="ic" aria-hidden="true"><use href="#i-mic"/></svg></button>' : ''}
            <button class="rond rond-sm pousse" type="button" data-act="del" aria-label="Supprimer le bloc" title="Supprimer"${S.p.blocks.length === 1 ? ' disabled' : ''}><svg class="ic" aria-hidden="true"><use href="#i-trash"/></svg></button>
          </div></div>`;
      }
      li.innerHTML = html;
      $('.txt', li).value = b.text;
      if (sel) $('.desc', li).value = b.desc;
      ol.appendChild(li);
    });
    $$('textarea', ol).forEach(autosize);
    S.p.blocks.forEach((_, i) => drawThumb(i));
    const avis = $('#st-avis');
    if (S.p.example) {
      avis.hidden = false;
      avis.textContent = 'Ceci est un exemple. Clique sur « Script » pour le remplacer par ton texte, ou modifie les blocs directement.';
    } else avis.hidden = true;
  }
  function select(i, o) {
    o = o || {};
    i = clamp(i, 0, S.p.blocks.length - 1);
    const same = i === S.sel;
    S.sel = i;
    if (!same) renderBlocks();
    if (!o.noSeek) { seek(timeline().blocks[i].start + 0.001); S.poster = !S.playing; drawFrame(); }
    if (o.scroll) { const li = $('#blocs').children[i]; li && li.scrollIntoView({ block: 'nearest', behavior: reduceMotion ? 'auto' : 'smooth' }); }
  }

  let draftTimer = 0;
  function bindBlocks() {
    const ol = $('#blocs');
    ol.addEventListener('input', (e) => {
      const li = e.target.closest('.bloc');
      if (!li) return;
      const i = +li.dataset.i, b = S.p.blocks[i];
      if (e.target.classList.contains('txt')) {
        b.text = e.target.value;
        autosize(e.target);
        if (!b.clip && !b.durManual) b.dur = Dir.estimateDur(b.text);
        clearTimeout(draftTimer);
        draftTimer = setTimeout(() => {
          if (b.src === 'local' || b.src === 'exemple') { if (b.src === 'local') redraft(i); }
          changed({ list: false });
          drawThumb(i);
          const head = $('.bloc-tete .tc', li);
          if (head) head.textContent = tc(timeline().blocks[i].start) + ' · ' + b.dur.toFixed(1) + ' s';
        }, 350);
      } else if (e.target.classList.contains('desc')) {
        b.desc = e.target.value;
        autosize(e.target);
        clearTimeout(draftTimer);
        draftTimer = setTimeout(() => changed({ list: false, keepPlaying: true }), 500);
      }
    });
    ol.addEventListener('change', (e) => {
      if (!e.target.classList.contains('dur')) return;
      const i = +e.target.closest('.bloc').dataset.i, b = S.p.blocks[i];
      b.dur = Math.round(clamp(parseFloat(String(e.target.value).replace(',', '.')) || b.dur, 0.5, 90) * 10) / 10;
      b.durManual = true;
      if (b.src === 'local') redraft(i);
      changed();
    });
    ol.addEventListener('keydown', (e) => {
      if (e.key === 'Enter' && (e.ctrlKey || e.metaKey) && e.target.classList.contains('desc')) { e.preventDefault(); generate(+e.target.closest('.bloc').dataset.i); }
      if (e.key === 'Enter' && e.target.classList.contains('retour')) { e.preventDefault(); applyFeedback(e.target.closest('.bloc')); }
    });
    ol.addEventListener('focusin', (e) => {
      const li = e.target.closest('.bloc');
      if (li && e.target.classList.contains('txt') && +li.dataset.i !== S.sel) {
        const i = +li.dataset.i, pos = e.target.selectionStart;
        select(i, { noSeek: S.playing });
        const ta = $('.txt', $('#blocs').children[i]);
        ta.focus();
        try { ta.setSelectionRange(pos, pos); } catch (err) {}
      }
    });
    ol.addEventListener('click', (e) => {
      const btn = e.target.closest('[data-act]');
      if (!btn) return;
      const li = btn.closest('.bloc'), i = +li.dataset.i;
      switch (btn.dataset.act) {
        case 'sel': select(i); break;
        case 'gen': generate(i); break;
        case 'stop': S.p.blocks[i].abort && S.p.blocks[i].abort.abort(); break;
        case 'retour': applyFeedback(li); break;
        case 'up': moveBlock(i, -1); break;
        case 'down': moveBlock(i, 1); break;
        case 'split': splitBlock(i); break;
        case 'merge': mergeBlock(i); break;
        case 'del': deleteBlock(i); break;
        case 'take': recordTake(i); break;
      }
    });
  }
  function applyFeedback(li) {
    const input = $('.retour', li);
    const v = input && input.value.trim();
    if (!v) return input && input.focus();
    generate(+li.dataset.i, v);
  }
  function moveBlock(i, d) {
    const bl = S.p.blocks, j = i + d;
    if (j < 0 || j >= bl.length) return;
    [bl[i], bl[j]] = [bl[j], bl[i]];
    S.sel = j;
    changed();
    seek(timeline().blocks[j].start + 0.001);
  }
  function splitBlock(i) {
    const b = S.p.blocks[i];
    const w = b.text.trim().split(/\s+/).filter(Boolean);
    if (w.length < 2 && b.dur < 1.2) return toast('Ce bloc est trop court pour être coupé.');
    /* on coupe à la ponctuation la plus proche du milieu, sinon au milieu des mots */
    let cut = Math.ceil(w.length / 2), best = Infinity;
    w.forEach((word, k) => { if (/[.,;:!?…]$/.test(word) && k < w.length - 1) { const d = Math.abs(k + 1 - w.length / 2); if (d < best) { best = d; cut = k + 1; } } });
    const t1 = w.slice(0, cut).join(' '), t2 = w.slice(cut).join(' ');
    const ratio = b.text.trim() ? clamp(t1.length / Math.max(1, t1.length + t2.length), 0.15, 0.85) : 0.5;
    const nb = makeBlock(t2);
    b.text = t1;
    if (b.clip && b.clip.src === 'voice') {
      let mid = b.clip.s + (b.clip.e - b.clip.s) * ratio;
      const near = S.voice.cuts.filter((c) => c.t > b.clip.s + 0.3 && c.t < b.clip.e - 0.3).sort((x, y) => Math.abs(x.t - mid) - Math.abs(y.t - mid))[0];
      if (near && Math.abs(near.t - mid) < (b.clip.e - b.clip.s) * 0.3) mid = near.t;
      nb.clip = { src: 'voice', s: mid, e: b.clip.e };
      b.clip.e = mid;
      nb.dur = nb.clip.e - nb.clip.s;
      b.dur = b.clip.e - b.clip.s;
    } else if (b.clip) {
      return toast('Ce bloc a sa propre prise de voix : réenregistre-le après l’avoir coupé.');
    } else {
      const d = b.dur;
      b.dur = Math.max(0.5, Math.round(d * ratio * 10) / 10);
      nb.dur = Math.max(0.5, Math.round((d - b.dur) * 10) / 10);
    }
    S.p.blocks.splice(i + 1, 0, nb);
    redraft(i);
    redraft(i + 1);
    changed();
  }
  function mergeBlock(i) {
    const bl = S.p.blocks, a = bl[i], b = bl[i + 1];
    if (!b) return;
    if ((a.clip || b.clip) && boundaryKind(i) !== 'voice') return toast('Ces deux blocs n’ont pas des voix qui se suivent : impossible de les fusionner.');
    a.text = (a.text.trim() + ' ' + b.text.trim()).trim();
    if (!a.desc && b.desc) a.desc = b.desc;
    if (a.clip) { a.clip.e = b.clip.e; a.dur = a.clip.e - a.clip.s; } else a.dur = Math.round((a.dur + b.dur) * 10) / 10;
    bl.splice(i + 1, 1);
    if (a.src === 'local') redraft(i);
    changed();
  }
  function deleteBlock(i) {
    const bl = S.p.blocks;
    if (bl.length <= 1) return;
    const [gone] = bl.splice(i, 1);
    S.sel = clamp(S.sel > i ? S.sel - 1 : S.sel, 0, bl.length - 1);
    changed();
    toast('Bloc ' + (i + 1) + ' supprimé.', { action: { label: 'Annuler', fn: () => { S.p.blocks.splice(i, 0, gone); S.sel = i; changed(); } } });
  }

  /* ---------- Génération ---------- */
  async function generate(i, feedback) {
    const b = S.p.blocks[i];
    if (!b || b.busy) return;
    await AI.init();
    if (AI.mode() === 'local') {
      redraft(i);
      changed({ keepPlaying: true });
      if (!generate.told) { generate.told = true; toast(HOSTED ? 'Brouillon refait par le réalisateur local.' : 'Brouillon refait. Connecte Claude (bouton en haut) pour une animation sur mesure.'); }
      return;
    }
    const f = fmt();
    b.busy = true;
    b.abort = new AbortController();
    renderBlocks();
    try {
      const scene = await AI.generateScene({ project: S.p, index: S.p.blocks.indexOf(b), w: f.w, h: f.h, dur: b.dur, assets: assetList(), feedback: feedback || null, current: feedback ? b.scene : null, signal: b.abort.signal });
      b.scene = scene;
      b.src = 'claude';
      b.fmt = S.p.format;
    } catch (e) {
      if (e.code !== 'cancelled') toast(e.friendly ? e.message : 'La génération a échoué : ' + (e && e.message ? e.message : 'erreur inconnue'), { error: true });
      updateChip();
    } finally {
      b.busy = false;
      b.abort = null;
      changed({ keepPlaying: true });
    }
  }
  async function generateAll() {
    if (S.batch) { S.batch.abort(); return; }
    await AI.init();
    if (AI.mode() === 'local') {
      S.p.blocks.forEach((b, i) => { if (b.src === 'local') redraft(i); });
      changed();
      return toast(HOSTED ? 'Brouillons refaits pour tous les blocs.' : 'Brouillons refaits. Connecte Claude (bouton en haut) pour des animations sur mesure.');
    }
    const ctrl = (S.batch = new AbortController());
    const label = $('#btn-tout-txt');
    const todo = S.p.blocks.slice();
    try {
      if (todo.some((b) => !b.desc.trim() && b.text.trim())) {
        label.textContent = 'Idées en cours… (arrêter)';
        const ideas = await AI.suggestIdeas(S.p, ctrl.signal);
        todo.forEach((b, k) => { if (!b.desc.trim() && ideas[k]) b.desc = ideas[k]; });
        changed({ keepPlaying: true });
      }
      let done = 0;
      const next = async () => {
        while (todo.length && !ctrl.signal.aborted) {
          const b = todo.shift();
          const i = S.p.blocks.indexOf(b);
          if (i < 0) continue;
          label.textContent = `Scène ${done + 1} sur ${S.p.blocks.length}… (arrêter)`;
          const stop = () => b.abort && b.abort.abort();
          ctrl.signal.addEventListener('abort', stop);
          await generate(i);
          ctrl.signal.removeEventListener('abort', stop);
          done++;
          if (AI.mode() === 'local') ctrl.abort();
        }
      };
      await Promise.all([next(), next()]);
      if (!ctrl.signal.aborted) toast('Toutes les scènes sont prêtes.');
    } catch (e) {
      if (e.code !== 'cancelled') toast(e.friendly ? e.message : 'La génération a échoué.', { error: true });
    } finally {
      S.batch = null;
      label.textContent = 'Tout générer';
      updateChip();
    }
  }

  /* ---------- Script ---------- */
  function openScript() {
    const ta = $('#script-txt');
    ta.value = S.p.example ? '' : S.p.blocks.map((b) => b.text).filter(Boolean).join('\n\n');
    $('#script-alerte').hidden = true;
    countScript();
    $('#dlg-script').showModal();
    ta.focus();
  }
  function countScript() {
    const txt = $('#script-txt').value;
    const n = Dir.splitScript(txt).length;
    const words = txt.trim() ? txt.trim().split(/\s+/).length : 0;
    $('#script-compte').textContent = words ? `${words} mots · ${n} bloc${n > 1 ? 's' : ''} · environ ${dureeLisible(Dir.estimateDur(txt) )} à voix haute` : 'Aucun texte pour l’instant.';
  }
  function applyScript() {
    const parts = Dir.splitScript($('#script-txt').value);
    if (!parts.length) { const a = $('#script-alerte'); a.hidden = false; a.textContent = 'Écris au moins une phrase.'; return; }
    const hadClaude = S.p.blocks.some((b) => b.src === 'claude');
    const alerte = $('#script-alerte');
    if (hadClaude && alerte.hidden) {
      alerte.hidden = false;
      alerte.textContent = 'Les scènes déjà composées par Claude seront remplacées. Clique encore pour confirmer.';
      return;
    }
    const old = new Map(S.p.blocks.map((b) => [b.text.trim(), b]));
    S.p.blocks = parts.map((t) => {
      const keep = old.get(t.trim());
      if (keep && !S.p.example) return Object.assign(keep, { clip: null, dur: keep.durManual ? keep.dur : Dir.estimateDur(t) });
      return makeBlock(t);
    });
    S.takes = {};
    S.sel = 0;
    S.t = 0;
    S.p.example = false;
    if (/^Exemple/.test(S.p.name)) { S.p.name = 'Ma vidéo'; $('#p-nom').value = S.p.name; }
    if (S.voice) alignVoice();
    S.p.blocks.forEach((b, i) => { if (!b.scene || b.src !== 'claude') redraft(i); });
    $('#dlg-script').close();
    changed();
    toast(`${parts.length} bloc${parts.length > 1 ? 's' : ''} créé${parts.length > 1 ? 's' : ''}. Décris l’animation de chacun, ou clique sur « Tout générer ».`);
  }

  /* ---------- Voix ---------- */
  const V = { original: null, segs: null, tight: null, rec: null, raf: 0 };
  function voiceStep(step) {
    $('#voix-choix').hidden = step !== 'choix';
    $('#voix-enreg').hidden = step !== 'enreg';
    $('#voix-analyse').hidden = step !== 'analyse';
    $('#voix-etat').hidden = true;
  }
  function openVoice() {
    voiceStep('choix');
    $('#voix-rec').hidden = !AK.canRecord();
    $('#voix-rec-note').hidden = AK.canRecord();
    $('#voix-retirer').hidden = !S.voice && !Object.keys(S.takes).length;
    $('#dlg-voix').showModal();
  }
  function voiceState(msg) {
    const el = $('#voix-etat');
    el.hidden = !msg;
    el.textContent = msg || '';
  }
  async function loadVoice(blob) {
    voiceState('Lecture du fichier…');
    try {
      V.original = await AK.decode(blob);
    } catch (e) {
      return voiceState(e.message);
    }
    if (V.original.duration < 0.5) return voiceState('Cet enregistrement est trop court.');
    voiceStep('analyse');
    analyseVoice();
  }
  function analyseVoice() {
    const sens = parseFloat($('#v-sens').value), maxPause = parseFloat($('#v-pause').value);
    V.segs = AK.findSpeech(V.original, sens);
    V.tight = AK.tighten(V.original, V.segs, maxPause);
    $('#v-orig').textContent = dureeLisible(V.original.duration);
    $('#v-garde').textContent = dureeLisible(V.tight.buffer.duration);
    $('#v-pauses').textContent = String(V.tight.cuts.filter((c) => c.gap > maxPause + 0.01).length);
    const c = $('#voix-onde'), x = c.getContext('2d');
    const W = c.width, H = c.height, pk = AK.peaks(V.original, W / 2), dur = V.original.duration;
    x.clearRect(0, 0, W, H);
    x.fillStyle = 'rgba(79, 214, 156, 0.2)';
    for (const g of V.segs) x.fillRect((g.s / dur) * W, 0, ((g.e - g.s) / dur) * W, H);
    for (let i = 0; i < pk.length; i++) {
      const t = (i / pk.length) * dur;
      const voiced = V.segs.some((g) => t >= g.s && t <= g.e);
      x.fillStyle = voiced ? '#E8EBF5' : '#5C6480';
      const h = Math.max(2, pk[i] * (H - 12));
      x.fillRect(i * 2, (H - h) / 2, 1.4, h);
    }
  }
  /** Répartit la voix nettoyée (S.voice) sur les blocs du projet. */
  function alignVoice() {
    const v = S.voice, dur = v.buffer.duration;
    const hasText = S.p.blocks.some((b) => b.text.trim());
    if (!hasText || S.p.example) {
      /* pas de script : on crée les blocs à partir des pauses de la voix, un toutes les 6 secondes environ */
      const n = Math.max(1, Math.round(dur / 6));
      S.p.blocks = Array.from({ length: n }, () => makeBlock(''));
      S.p.example = false;
      S.sel = 0;
    }
    const bl = S.p.blocks;
    const weights = bl.map((b) => (b.text.trim() ? Dir.estimateDur(b.text) : 1));
    const bounds = AK.alignBlocks(v.cuts, dur, weights);
    let prev = 0;
    bl.forEach((b, i) => {
      const e = i < bl.length - 1 ? bounds[i] : dur;
      b.clip = { src: 'voice', s: prev, e };
      b.dur = Math.max(0.3, e - prev);
      b.durManual = false;
      prev = e;
      if (b.src === 'local' || !b.scene) redraft(i);
    });
    S.takes = {};
  }
  function applyVoice() {
    S.voice = { buffer: V.tight.buffer, cuts: V.tight.cuts, wav: null };
    const hadText = S.p.blocks.some((b) => b.text.trim()) && !S.p.example;
    alignVoice();
    if (/^Exemple/.test(S.p.name)) { S.p.name = 'Ma vidéo'; $('#p-nom').value = S.p.name; }
    V.original = V.segs = V.tight = null;
    $('#dlg-voix').close();
    S.t = 0;
    changed();
    toast(hadText ? 'Voix répartie sur les blocs. Glisse les frontières sur la timeline si une coupe tombe mal.' : `${S.p.blocks.length} blocs créés à partir de ta voix. Décris l’animation de chacun.`);
  }
  function removeVoice() {
    S.voice = null;
    S.takes = {};
    S.p.blocks.forEach((b, i) => { b.clip = null; if (!b.durManual) b.dur = Dir.estimateDur(b.text); if (b.src === 'local') redraft(i); });
    $('#dlg-voix').close();
    changed();
    toast('Voix retirée : les durées sont de nouveau estimées d’après le texte.');
  }
  async function startRecording(onDone, prompterHtml) {
    try {
      V.rec = await AK.record();
    } catch (e) {
      return voiceState(e.message);
    }
    voiceStep('enreg');
    $('#prompteur').innerHTML = prompterHtml;
    const t0 = performance.now();
    const loop = () => {
      if (!V.rec) return;
      $('#rec-tc').textContent = tc((performance.now() - t0) / 1000);
      $('#rec-niveau').style.width = Math.round(V.rec.level() * 100) + '%';
      V.raf = requestAnimationFrame(loop);
    };
    loop();
    $('#rec-stop').onclick = async () => {
      const rec = V.rec;
      V.rec = null;
      cancelAnimationFrame(V.raf);
      const blob = await rec.stop();
      onDone(blob);
    };
  }
  function recordTake(i) {
    const b = S.p.blocks[i];
    voiceStep('choix');
    $('#dlg-voix').showModal();
    startRecording(async (blob) => {
      voiceStep('choix');
      voiceState('Traitement de la prise…');
      try {
        const buf = AK.trim(await AK.decode(blob));
        S.takes[b.id] = { buffer: buf, wav: null };
        b.clip = { src: 'take', s: 0, e: buf.duration };
        b.dur = Math.max(0.3, buf.duration);
        b.durManual = false;
        if (b.src === 'local') redraft(S.p.blocks.indexOf(b));
        $('#dlg-voix').close();
        changed();
        toast('Prise enregistrée pour le bloc ' + (S.p.blocks.indexOf(b) + 1) + '.');
      } catch (e) {
        voiceState(e.message);
      }
    }, `<p>${esc(b.text || 'Bloc ' + (i + 1))}</p>`);
  }
  function bindVoice() {
    $('#voix-fichier').addEventListener('change', (e) => { const f = e.target.files[0]; e.target.value = ''; if (f) loadVoice(f); });
    $('#voix-rec').addEventListener('click', () => startRecording(loadVoice, S.p.blocks.map((b) => `<p>${esc(b.text)}</p>`).join('') || '<p>Parle librement : Bobine créera les blocs d’après tes pauses.</p>'));
    $('#v-sens').addEventListener('input', analyseVoice);
    $('#v-pause').addEventListener('change', analyseVoice);
    $('#voix-autre').addEventListener('click', () => voiceStep('choix'));
    $('#voix-ok').addEventListener('click', applyVoice);
    $('#voix-retirer').addEventListener('click', removeVoice);
    $('#dlg-voix').addEventListener('close', () => { if (V.rec) { V.rec.cancel(); V.rec = null; cancelAnimationFrame(V.raf); } });
  }

  /* ---------- Images ---------- */
  async function addAsset(blob, name, silent) {
    let img, w, h;
    try {
      img = await createImageBitmap(blob);
      w = img.width;
      h = img.height;
    } catch (e) {
      /* SVG et formats que createImageBitmap refuse : on passe par une balise image */
      const url = URL.createObjectURL(blob);
      img = new Image();
      await new Promise((res, rej) => { img.onload = res; img.onerror = () => rej(new Error('Image illisible : ' + name)); img.src = url; });
      w = img.naturalWidth || 512;
      h = img.naturalHeight || 512;
    }
    let base = slug(name.replace(/\.[a-z0-9]+$/i, '')), n = base, k = 2;
    while (S.assets[n]) n = base + '-' + k++;
    S.assets[n] = { img, w, h, blob, url: URL.createObjectURL(blob) };
    if (!silent) renderAssets();
    return n;
  }
  function renderAssets() {
    const ul = $('#images-liste');
    ul.textContent = '';
    const names = Object.keys(S.assets);
    $('#images-vide').hidden = names.length > 0;
    for (const n of names) {
      const li = document.createElement('li');
      li.innerHTML = `<img alt=""><div class="nom"><span>@${esc(n)}</span><button class="rond rond-sm rond-nu" type="button" aria-label="Retirer ${esc(n)}"><svg class="ic" aria-hidden="true"><use href="#i-trash"/></svg></button></div>`;
      $('img', li).src = S.assets[n].url;
      $('button', li).onclick = () => { URL.revokeObjectURL(S.assets[n].url); delete S.assets[n]; renderAssets(); changed({ list: false }); };
      ul.appendChild(li);
    }
  }
  function bindAssets() {
    $('#images-fichier').addEventListener('change', async (e) => {
      const files = Array.from(e.target.files);
      e.target.value = '';
      for (const f of files) {
        if (f.size > 12 * 1024 * 1024) { toast(f.name + ' dépasse 12 Mo : image ignorée.', { error: true }); continue; }
        try { await addAsset(f, f.name); } catch (err) { toast(err.message, { error: true }); }
      }
      changed({ list: false });
    });
  }

  /* ---------- Claude ---------- */
  function updateChip() {
    const m = AI.mode();
    const chip = $('#ia-chip');
    chip.classList.toggle('on', m !== 'local');
    $('#ia-chip-txt').textContent = m === 'app' ? 'Claude connecté' : m === 'api' ? 'Claude · clé API' : HOSTED ? 'Brouillons locaux' : 'Connecter Claude';
  }
  function openAI() {
    const m = AI.mode();
    $('#ia-etat').textContent = m === 'app' ? 'Claude est connecté avec ton compte.' : m === 'api' ? 'Claude est connecté avec ta clé API.' : 'Claude n’est pas connecté : Bobine compose des brouillons locaux.';
    $('#ia-app').hidden = m !== 'app';
    $('#ia-absent').hidden = !(HOSTED && m === 'local');
    $('#ia-cle').hidden = HOSTED;
    if (!HOSTED) {
      $('#ia-cle-val').value = Store.pref.get('cle', '');
      const sel = $('#ia-modele');
      sel.textContent = '';
      for (const mo of AI.MODELS) sel.add(new Option(`${mo.label} — ${mo.hint}`, mo.id, false, mo.id === AI.model()));
      $('#ia-oublier').hidden = !Store.pref.get('cle', '');
    }
    $('#dlg-ia').showModal();
  }
  function bindAI() {
    $('#ia-chip').addEventListener('click', openAI);
    $('#ia-cle').addEventListener('submit', (e) => {
      e.preventDefault();
      const key = $('#ia-cle-val').value.trim();
      Store.pref.set('cle', key);
      Store.pref.set('modele', $('#ia-modele').value);
      updateChip();
      renderBlocks();
      $('#dlg-ia').close();
      toast(key ? 'Clé enregistrée. Les prochaines scènes seront composées par Claude.' : 'Aucune clé : Bobine reste sur les brouillons locaux.');
    });
    $('#ia-oublier').addEventListener('click', () => {
      Store.pref.set('cle', '');
      updateChip();
      renderBlocks();
      $('#dlg-ia').close();
      toast('Clé oubliée.');
    });
  }

  /* ---------- Export ---------- */
  const X = { ctrl: null, blob: null, name: '', url: null };
  function exStep(s) {
    $('#ex-reglages').hidden = s !== 'reglages';
    $('#ex-cours').hidden = s !== 'cours';
    $('#ex-fini').hidden = s !== 'fini';
  }
  async function exSummary() {
    const q = +$('input[name="ex-q"]:checked').value, fps = +$('input[name="ex-fps"]:checked').value;
    const [W, H] = B.Exporter.SIZES[S.p.format][q];
    const tl = timeline();
    const cap = await B.Exporter.probe(W, H, tl.hasAudio, 48000);
    const base = `${W} × ${H}, ${fps} images/s, ${dureeLisible(tl.total)}${tl.hasAudio ? ', avec la voix' : ', sans son'}.`;
    $('#ex-go').disabled = cap.mode === 'none';
    $('#ex-resume').textContent = cap.mode === 'webcodecs' ? base + ' Export rapide en MP4.' : cap.mode === 'recorder' ? base + ` Ce navigateur n’a pas l’encodeur rapide : la vidéo sera enregistrée en temps réel (${dureeLisible(tl.total)}), au format ${cap.ext.toUpperCase()}.` : 'Ce navigateur ne sait pas encoder de vidéo. Essaie avec Chrome, Edge ou Firefox récents.';
  }
  function openExport() {
    if (S.playing) pause();
    exStep('reglages');
    exSummary();
    $('#dlg-export').showModal();
  }
  async function runExport() {
    const q = +$('input[name="ex-q"]:checked').value, fps = +$('input[name="ex-fps"]:checked').value;
    const [W, H] = B.Exporter.SIZES[S.p.format][q];
    const tl = timeline();
    exStep('cours');
    X.ctrl = new AbortController();
    const setP = (p) => {
      const pct = Math.round(p * 100);
      $('#ex-pct').textContent = pct + ' %';
      $('#ex-barre-i').style.width = pct + '%';
      $('#ex-barre').setAttribute('aria-valuenow', pct);
    };
    setP(0);
    try {
      const audio = tl.hasAudio ? AK.mixdown(tl.blocks.filter((b) => b.audio).map((b) => ({ start: b.start, dur: b.dur, buffer: b.audio.buffer, s: b.audio.s, e: b.audio.e })), tl.total) : null;
      const t0 = performance.now();
      const res = await B.Exporter.run({ timeline: tl, duration: tl.total, W, H, fps, quality: q, theme: theme(), assets: S.assets, audio, onProgress: setP, signal: X.ctrl.signal });
      X.blob = res.blob;
      X.name = slug(S.p.name) + '.' + res.ext;
      const mb = res.blob.size / 1048576;
      $('#ex-ok-txt').textContent = `${X.name} — ${mb.toFixed(1).replace('.', ',')} Mo, encodée en ${dureeLisible((performance.now() - t0) / 1000)}.`;
      const video = $('#ex-video');
      if (X.url) URL.revokeObjectURL(X.url);
      X.url = null;
      video.hidden = true;
      if (!HOSTED) {
        X.url = URL.createObjectURL(res.blob);
        video.src = X.url;
        video.hidden = false;
      }
      $('#ex-fini-note').textContent = HOSTED ? 'Clique sur « Enregistrer la vidéo » : une confirmation te demandera où la mettre.' : 'Vérifie l’aperçu, puis enregistre le fichier.';
      exStep('fini');
    } catch (e) {
      exStep('reglages');
      if (e.name !== 'AbortError') toast('L’export a échoué : ' + (e && e.message ? e.message : 'erreur inconnue'), { error: true });
    } finally {
      X.ctrl = null;
    }
  }
  async function saveExport() {
    if (!X.blob) return;
    if (HOSTED) {
      let dl = null;
      try { dl = await window.claude.use('downloads'); } catch (e) {}
      if (!dl) {
        /* vue sans service d'enregistrement : on tente le téléchargement direct du navigateur */
        const link = document.createElement('a');
        link.href = URL.createObjectURL(X.blob);
        link.download = X.name;
        document.body.appendChild(link);
        link.click();
        link.remove();
        return toast('Si rien ne se télécharge, ouvre cette page dans l’application Claude pour enregistrer la vidéo.');
      }
      try {
        await dl.save({ filename: X.name, data: X.blob });
        toast('Vidéo enregistrée.');
      } catch (e) {
        if (e && e.code === 'declined') return;
        toast(e && e.code === 'too_large' ? 'Fichier trop lourd pour cette vue : essaie une définition plus basse.' : 'La vidéo n’a pas pu être enregistrée ici.', { error: true });
      }
      return;
    }
    const a = document.createElement('a');
    a.href = X.url || URL.createObjectURL(X.blob);
    a.download = X.name;
    document.body.appendChild(a);
    a.click();
    a.remove();
    toast('Téléchargement lancé : ' + X.name);
  }
  function bindExport() {
    $('#btn-export').addEventListener('click', openExport);
    $$('#ex-reglages input').forEach((el) => el.addEventListener('change', exSummary));
    $('#ex-go').addEventListener('click', runExport);
    $('#ex-stop').addEventListener('click', () => X.ctrl && X.ctrl.abort());
    $('#ex-encore').addEventListener('click', () => { exStep('reglages'); exSummary(); });
    $('#ex-save').addEventListener('click', saveExport);
    $('#dlg-export').addEventListener('close', () => { X.ctrl && X.ctrl.abort(); const v = $('#ex-video'); try { v.pause(); } catch (e) {} });
  }

  /* ---------- Réglages du projet ---------- */
  function syncSettings() {
    $('#p-nom').value = S.p.name;
    $$('.seg button').forEach((b) => b.setAttribute('aria-pressed', b.dataset.format === S.p.format ? 'true' : 'false'));
    $('#p-theme').value = S.p.theme;
    $('#p-transition').value = S.p.transition;
    $('#p-captions').checked = S.p.captions;
  }
  function bindSettings() {
    const sel = $('#p-theme');
    for (const k in En.THEMES) sel.add(new Option(En.THEMES[k].name, k));
    $('#p-nom').addEventListener('input', (e) => { S.p.name = e.target.value.trim() || 'Ma vidéo'; if (S.p.example) { S.p.example = false; S.p.id = uid(); renderBlocks(); } scheduleSave(); });
    $$('.seg button').forEach((b) => b.addEventListener('click', () => {
      if (S.p.format === b.dataset.format) return;
      S.p.format = b.dataset.format;
      S.p.blocks.forEach((bk, i) => { if (bk.src === 'local') redraft(i); });
      syncSettings();
      changed({ keepExample: true });
      fitScreen();
    }));
    sel.addEventListener('change', () => { S.p.theme = sel.value; changed({ keepExample: true, keepPlaying: true }); });
    $('#p-transition').addEventListener('change', (e) => { S.p.transition = e.target.value; changed({ keepExample: true, list: false, keepPlaying: true }); });
    $('#p-captions').addEventListener('change', (e) => { S.p.captions = e.target.checked; changed({ keepExample: true, list: false, keepPlaying: true }); });
  }

  /* ---------- Studio : démarrage ---------- */
  let studioBoot = null;
  function startStudio() {
    if (studioBoot) return studioBoot;
    studioBoot = (async () => {
      bindSettings();
      bindBlocks();
      bindTl();
      bindVoice();
      bindAssets();
      bindAI();
      bindExport();
      $('#btn-script').addEventListener('click', openScript);
      $('#script-txt').addEventListener('input', () => { $('#script-alerte').hidden = true; countScript(); });
      $('#script-ok').addEventListener('click', applyScript);
      $('#btn-voix').addEventListener('click', openVoice);
      $('#btn-images').addEventListener('click', () => { renderAssets(); $('#dlg-images').showModal(); });
      $('#btn-tout').addEventListener('click', generateAll);
      $('#btn-ajout').addEventListener('click', () => {
        S.p.blocks.push(makeBlock(''));
        S.sel = S.p.blocks.length - 1;
        redraft(S.sel);
        changed();
        const li = $('#blocs').lastElementChild;
        li && $('.txt', li).focus();
      });
      $('#t-play').addEventListener('click', () => (S.playing ? pause() : play()));
      $('#t-prev').addEventListener('click', () => { const i = blockAt(S.t); const b = timeline().blocks[i]; select(S.t - b.start > 0.6 ? i : i - 1, { scroll: true }); });
      $('#t-next').addEventListener('click', () => select(blockAt(S.t) + 1, { scroll: true }));
      $$('[data-fermer]').forEach((b) => b.addEventListener('click', () => b.closest('dialog').close()));
      document.addEventListener('keydown', (e) => {
        if ($('#vue-studio').hidden || e.target.closest('input, textarea, select, button, dialog, a')) return;
        if (e.key === ' ') { e.preventDefault(); S.playing ? pause() : play(); }
        if (e.key === 'ArrowRight') select(blockAt(S.t) + 1, { scroll: true });
        if (e.key === 'ArrowLeft') select(blockAt(S.t) - 1, { scroll: true });
      });
      if (window.ResizeObserver) new ResizeObserver(() => fitScreen()).observe($('#ecran-zone'));
      window.addEventListener('resize', fitScreen);

      if (!(await restore())) {
        S.p = B.Demo.project();
        setSaved('exemple');
      }
      S.studioReady = true;
      S.poster = true;
      syncSettings();
      fitScreen();
      renderBlocks();
      renderTl();
      drawFrame();
      updateTransport();
      AI.init().then(() => { updateChip(); renderBlocks(); });
      En.loadFonts().then(() => { drawFrame.last = -2; drawFrame(); S.p.blocks.forEach((_, i) => drawThumb(i)); });
    })();
    return studioBoot;
  }

  /* ---------- Accueil : démonstration en direct ---------- */
  function startDemo() {
    const c = $('#demo-canvas');
    if (!c) return;
    const x = c.getContext('2d');
    const p = B.Demo.project();
    let start = 0;
    const blocks = p.blocks.map((b) => { const o = { scene: b.scene, start, dur: b.dur, text: b.text, desc: b.desc }; start += b.dur; return o; });
    const tl = { blocks, total: start, transition: 'cut', captions: false };
    const strip = $('#demo-strip');
    blocks.forEach((b, i) => {
      const btn = document.createElement('button');
      btn.type = 'button';
      btn.style.cssText = `--c:${COLORS[i % 6]};--d:${b.dur}`;
      btn.textContent = i + 1;
      btn.setAttribute('aria-label', `Bloc ${i + 1} : ${b.desc}`);
      btn.onclick = () => { t = b.start + 0.01; last = performance.now(); draw(); };
      strip.appendChild(btn);
    });
    let t = reduceMotion ? blocks[3].start + blocks[3].dur * 0.8 : 0, running = !reduceMotion, last = performance.now(), cur = -1;
    const size = () => {
      const w = c.clientWidth, dpr = Math.min(window.devicePixelRatio || 1, 2);
      if (!w) return;
      const W = Math.round(w * dpr), H = Math.round((w * dpr * 9) / 16);
      if (c.width !== W) { c.width = W; c.height = H; }
    };
    const draw = () => {
      size();
      const i = En.renderTimeline(x, tl, t, { W: c.width, H: c.height, theme: En.THEMES.minuit });
      $('#demo-tc').textContent = tc(t);
      if (i !== cur) {
        cur = i;
        $$('button', strip).forEach((b, k) => b.setAttribute('aria-current', k === i ? 'true' : 'false'));
        $('#demo-desc').textContent = blocks[i].desc;
      }
    };
    const loop = (now) => {
      const visible = !$('#vue-accueil').hidden && !document.hidden;
      if (running && visible) {
        t += Math.min(0.1, (now - last) / 1000);
        if (t >= tl.total) t = 0;
        draw();
      }
      last = now;
      requestAnimationFrame(loop);
    };
    const toggle = $('#demo-toggle');
    const sync = () => {
      $('use', toggle).setAttribute('href', running ? '#i-pause' : '#i-play');
      toggle.setAttribute('aria-label', running ? 'Mettre la démonstration en pause' : 'Lire la démonstration');
    };
    toggle.onclick = () => { running = !running; last = performance.now(); sync(); };
    sync();
    draw();
    window.addEventListener('resize', draw);
    En.loadFonts().then(draw);
    requestAnimationFrame(loop);
  }

  /* ---------- Navigation entre l'accueil et le studio ---------- */
  function route() {
    const studio = location.hash === '#studio';
    $('#vue-accueil').hidden = studio;
    $('#vue-studio').hidden = !studio;
    if (studio) {
      window.scrollTo(0, 0);
      startStudio().then(() => fitScreen());
    } else {
      if (S.playing) pause();
      if (location.hash === '#accueil' || !location.hash) window.scrollTo(0, 0);
    }
  }
  window.addEventListener('hashchange', route);
  startDemo();
  route();
})(window.Bobine);
