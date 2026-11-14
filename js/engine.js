/* Bobine — moteur de rendu des scènes (Canvas 2D).
   Une scène est un objet JSON déclaratif ; renderScene() en dessine l'image exacte à l'instant t.
   Fonction pure du temps : la même scène au même instant donne toujours la même image,
   ce qui permet l'aperçu, le défilement libre et l'export image par image. */
window.Bobine = window.Bobine || {};
(function (B) {
  'use strict';

  const TAU = Math.PI * 2;
  const clamp = (v, a, b) => (v < a ? a : v > b ? b : v);
  const lerp = (a, b, p) => a + (b - a) * p;

  const FONTS = {
    display: '"Bricolage Grotesque", "Arial Black", "Helvetica Neue", Arial, sans-serif',
    sans: '"Instrument Sans", "Helvetica Neue", Helvetica, Arial, sans-serif',
    serif: '"Instrument Serif", Georgia, "Times New Roman", serif',
    mono: '"DM Mono", ui-monospace, SFMono-Regular, Menlo, Consolas, monospace',
  };
  const EMOJI_FONT = '"Apple Color Emoji", "Segoe UI Emoji", "Noto Color Emoji", "Twemoji Mozilla", sans-serif';

  /* Palettes des vidéos. Les scènes référencent ces couleurs par jeton ($bg, $ink, $accent…),
     donc changer de palette recolore toute la vidéo sans rien régénérer. */
  const THEMES = {
    minuit: { name: 'Minuit', bg: '#0D1126', bg2: '#1B2454', ink: '#F5F7FF', muted: '#8E98C9', accent: '#FFD23F', accent2: '#5B8CFF', accent3: '#FF5D73' },
    craie: { name: 'Craie', bg: '#F3F5F1', bg2: '#DCE3D9', ink: '#15191C', muted: '#6B7570', accent: '#FF5630', accent2: '#1F6FEB', accent3: '#12A36D' },
    neon: { name: 'Néon', bg: '#09090E', bg2: '#1D1336', ink: '#FFFFFF', muted: '#8A85A6', accent: '#19F5C1', accent2: '#FF3DCB', accent3: '#FFE14D' },
    soleil: { name: 'Soleil', bg: '#FFC83A', bg2: '#FFAE00', ink: '#18130A', muted: '#6E5A1E', accent: '#18130A', accent2: '#E5383B', accent3: '#FFFFFF' },
    foret: { name: 'Forêt', bg: '#0F2A22', bg2: '#17473A', ink: '#F2F7EE', muted: '#8FB3A2', accent: '#C6F35E', accent2: '#FF9F5A', accent3: '#7AD7F0' },
  };

  const FORMATS = {
    '16:9': { w: 1920, h: 1080, label: '16:9', hint: 'YouTube, présentation' },
    '9:16': { w: 1080, h: 1920, label: '9:16', hint: 'Shorts, Reels, TikTok' },
    '1:1': { w: 1080, h: 1080, label: '1:1', hint: 'Carré' },
  };

  /* ---------- Courbes d'accélération ---------- */
  const bounce = (t) => {
    const n1 = 7.5625, d1 = 2.75;
    if (t < 1 / d1) return n1 * t * t;
    if (t < 2 / d1) return n1 * (t -= 1.5 / d1) * t + 0.75;
    if (t < 2.5 / d1) return n1 * (t -= 2.25 / d1) * t + 0.9375;
    return n1 * (t -= 2.625 / d1) * t + 0.984375;
  };
  const E = {
    linear: (t) => t,
    in: (t) => t * t * t,
    out: (t) => 1 - Math.pow(1 - t, 3),
    'in-out': (t) => (t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2),
    'out-back': (t) => 1 + 2.70158 * Math.pow(t - 1, 3) + 1.70158 * Math.pow(t - 1, 2),
    'in-back': (t) => 2.70158 * t * t * t - 1.70158 * t * t,
    'out-elastic': (t) => (t === 0 ? 0 : t === 1 ? 1 : Math.pow(2, -10 * t) * Math.sin(((t * 10 - 0.75) * TAU) / 3) + 1),
    'out-bounce': bounce,
    'out-expo': (t) => (t === 1 ? 1 : 1 - Math.pow(2, -10 * t)),
  };

  /* ---------- Validation : tout JSON entrant (Claude, import) passe par ici ---------- */
  const TYPES = ['text', 'counter', 'emoji', 'rect', 'circle', 'poly', 'line', 'path', 'chart', 'particles', 'image', 'group'];
  const FX = ['none', 'fade', 'pop', 'zoom', 'slide-up', 'slide-down', 'slide-left', 'slide-right', 'drop', 'spin', 'wipe', 'type', 'draw'];
  const LOOPS = ['float', 'pulse', 'wiggle', 'spin', 'blink', 'shake'];
  const TWEEN_KEYS = ['x', 'y', 'scale', 'rot', 'opacity', 'w', 'h', 'r', 'size', 'arc'];
  const CAM_KEYS = ['zoom', 'x', 'y', 'rot'];
  const PARTICLES = ['confetti', 'sparks', 'snow', 'bubbles', 'stars', 'rain', 'dust'];
  const COLOR_RE = /^(#[0-9a-f]{3,8}|rgba?\(\s*[\d.\s,%/]+\)|hsla?\(\s*[\d.\s,%/a-z]+\)|\$[a-z0-9]+|transparent)$/i;
  const PATH_RE = /^[MmLlHhVvCcSsQqTtAaZz0-9eE\s,.\-+]+$/;

  const sNum = (v, def, min, max) => {
    if (typeof v === 'string' && v.trim() !== '') v = parseFloat(v);
    return typeof v === 'number' && isFinite(v) ? clamp(v, min, max) : def;
  };
  const sStr = (v, def, max) => (typeof v === 'string' ? v.slice(0, max) : typeof v === 'number' ? String(v) : def);
  const sEnum = (v, list, def) => (list.includes(v) ? v : def);
  const sColor = (v, def) => (typeof v === 'string' && COLOR_RE.test(v.trim()) ? v.trim() : def);
  const sColors = (arr, max) => (Array.isArray(arr) ? arr.map((c) => sColor(c, null)).filter(Boolean).slice(0, max) : []);

  function sFx(v, defDur) {
    if (!v) return null;
    if (typeof v === 'string') v = { fx: v };
    if (typeof v !== 'object') return null;
    const fx = sEnum(v.fx, FX, null);
    if (!fx || fx === 'none') return null;
    return { fx, dur: sNum(v.dur, defDur, 0.05, 20), ease: sEnum(v.ease, Object.keys(E), null), dist: sNum(v.dist, null, 0, 4000) };
  }
  function sLoop(v) {
    if (!v) return null;
    if (typeof v === 'string') v = { fx: v };
    if (typeof v !== 'object') return null;
    const fx = sEnum(v.fx, LOOPS, null);
    if (!fx) return null;
    return { fx, amp: sNum(v.amp, null, 0, 2000), period: sNum(v.period, null, 0.1, 120) };
  }
  function sTweens(arr, keys) {
    if (!Array.isArray(arr)) return [];
    const out = [];
    for (const tw of arr.slice(0, 40)) {
      if (!tw || typeof tw !== 'object' || !tw.to || typeof tw.to !== 'object') continue;
      const to = {};
      for (const k of keys) {
        const n = sNum(tw.to[k], null, -20000, 20000);
        if (n !== null) to[k] = n;
      }
      if (!Object.keys(to).length) continue;
      out.push({ t: sNum(tw.t, 0, 0, 600), dur: sNum(tw.dur, 0.6, 0, 120), ease: sEnum(tw.ease, Object.keys(E), 'in-out'), to });
    }
    return out.sort((a, b) => a.t - b.t);
  }
  function sTextStyle(L, o, defSize) {
    o.size = sNum(L.size, defSize, 6, 1200);
    o.font = sEnum(L.font, Object.keys(FONTS), 'display');
    o.weight = sNum(L.weight, o.font === 'display' ? 800 : o.font === 'serif' ? 400 : 600, 100, 900);
    o.color = sColor(L.color, '$ink');
    o.align = sEnum(L.align, ['left', 'center', 'right'], 'center');
    o.maxw = sNum(L.maxw, null, 40, 8000);
    o.lh = sNum(L.lh, 1.08, 0.7, 3);
    o.ls = sNum(L.ls, 0, -40, 200);
    o.upper = !!L.upper;
    o.stroke = sColor(L.stroke, null);
    o.sw = sNum(L.sw, 0, 0, 200);
    o.bg = sColor(L.bg, null);
  }
  function sShape(L, o, defFill) {
    o.fill = sColor(L.fill, L.stroke ? null : defFill);
    o.stroke = sColor(L.stroke, null);
    o.sw = sNum(L.sw, o.stroke ? 6 : 0, 0, 400);
  }

  function sLayer(L, budget, depth) {
    if (!L || typeof L !== 'object' || !TYPES.includes(L.type)) return null;
    if (++budget.n > 90) return null;
    const o = { type: L.type };
    o.x = sNum(L.x, 0, -20000, 20000);
    o.y = sNum(L.y, 0, -20000, 20000);
    o.rot = sNum(L.rot, 0, -7200, 7200);
    o.scale = sNum(L.scale, 1, 0, 40);
    o.opacity = sNum(L.opacity, 1, 0, 1);
    o.t0 = sNum(L.t0, 0, 0, 600);
    o.t1 = sNum(L.t1, null, 0, 600);
    o.in = sFx(L.in, 0.5);
    o.out = sFx(L.out, 0.35);
    o.loop = sLoop(L.loop);
    o.anim = sTweens(L.anim, TWEEN_KEYS);
    if (L.shadow && typeof L.shadow === 'object') {
      o.shadow = { color: sColor(L.shadow.color, 'rgba(0,0,0,0.35)'), blur: sNum(L.shadow.blur, 24, 0, 300), x: sNum(L.shadow.x, 0, -400, 400), y: sNum(L.shadow.y, 10, -400, 400) };
    }
    switch (L.type) {
      case 'text':
        o.text = sStr(L.text, '', 600);
        if (!o.text.trim()) return null;
        sTextStyle(L, o, 96);
        o.split = sEnum(L.split, ['none', 'word', 'char', 'line'], 'none');
        o.stagger = sNum(L.stagger, o.split === 'char' ? 0.03 : o.split === 'line' ? 0.14 : 0.07, 0, 3);
        break;
      case 'counter':
        sTextStyle(L, o, 200);
        o.from = sNum(L.from, 0, -1e12, 1e12);
        o.to = sNum(L.to, 100, -1e12, 1e12);
        o.decimals = sNum(L.decimals, 0, 0, 3);
        o.prefix = sStr(L.prefix, '', 24);
        o.suffix = sStr(L.suffix, '', 24);
        o.dur = sNum(L.dur, 1.6, 0.05, 60);
        o.ease = sEnum(L.ease, Object.keys(E), 'out-expo');
        break;
      case 'emoji':
        o.char = sStr(L.char, '✨', 16);
        o.size = sNum(L.size, 220, 8, 2400);
        break;
      case 'rect':
        o.w = sNum(L.w, 200, 0, 20000);
        o.h = sNum(L.h, 200, 0, 20000);
        o.r = sNum(L.r, 0, 0, 10000);
        o.ax = sNum(L.ax, 0.5, 0, 1);
        o.ay = sNum(L.ay, 0.5, 0, 1);
        sShape(L, o, '$accent');
        break;
      case 'circle':
        o.r = sNum(L.r, 100, 0, 10000);
        o.arc = sNum(L.arc, 1, 0, 1);
        sShape(L, o, '$accent');
        break;
      case 'poly':
        o.sides = Math.round(sNum(L.sides, 5, 3, 24));
        o.r = sNum(L.r, 100, 0, 10000);
        o.inner = sNum(L.inner, 1, 0.05, 1);
        sShape(L, o, '$accent');
        break;
      case 'line': {
        const pts = Array.isArray(L.points) ? L.points : [];
        o.points = pts
          .slice(0, 60)
          .map((p) => (Array.isArray(p) ? [sNum(p[0], null, -20000, 20000), sNum(p[1], null, -20000, 20000)] : null))
          .filter((p) => p && p[0] !== null && p[1] !== null);
        if (o.points.length < 2) return null;
        o.stroke = sColor(L.stroke, '$ink');
        o.sw = sNum(L.sw, 8, 0.5, 400);
        o.arrow = !!L.arrow;
        o.smooth = !!L.smooth;
        o.dash = Array.isArray(L.dash) ? L.dash.slice(0, 4).map((d) => sNum(d, 10, 0, 2000)) : null;
        break;
      }
      case 'path':
        o.d = sStr(L.d, '', 6000);
        if (!o.d || !PATH_RE.test(o.d)) return null;
        sShape(L, o, '$accent');
        break;
      case 'chart': {
        o.kind = sEnum(L.kind, ['bars', 'line', 'donut'], 'bars');
        o.w = sNum(L.w, 900, 40, 8000);
        o.h = sNum(L.h, 520, 40, 8000);
        o.data = (Array.isArray(L.data) ? L.data : [])
          .slice(0, 14)
          .map((d) => (d && typeof d === 'object' ? { label: sStr(d.label, '', 28), value: sNum(d.value, 0, -1e12, 1e12), color: sColor(d.color, null) } : null))
          .filter(Boolean);
        if (!o.data.length) return null;
        o.colors = sColors(L.colors, 12);
        o.ink = sColor(L.ink, '$ink');
        o.dur = sNum(L.dur, 1.4, 0.05, 60);
        o.unit = sStr(L.unit, '', 12);
        o.showValues = L.showValues !== false;
        o.size = sNum(L.size, null, 8, 400);
        o.center = sStr(L.center, '', 24);
        break;
      }
      case 'particles':
        o.kind = sEnum(L.kind, PARTICLES, 'confetti');
        o.count = Math.round(sNum(L.count, 80, 1, 320));
        o.colors = sColors(L.colors, 8);
        o.burst = !!L.burst;
        o.speed = sNum(L.speed, 1, 0.05, 6);
        o.size = sNum(L.size, 1, 0.2, 6);
        o.seed = Math.round(sNum(L.seed, 7, 0, 99999));
        break;
      case 'image':
        o.asset = sStr(L.asset, '', 80).replace(/^@/, '');
        o.w = sNum(L.w, 600, 10, 8000);
        o.h = sNum(L.h, 600, 10, 8000);
        o.r = sNum(L.r, 0, 0, 4000);
        o.fit = sEnum(L.fit, ['contain', 'cover'], 'contain');
        break;
      case 'group':
        if (depth >= 3) return null;
        o.layers = sLayers(L.layers, budget, depth + 1);
        if (!o.layers.length) return null;
        break;
    }
    return o;
  }
  function sLayers(arr, budget, depth) {
    if (!Array.isArray(arr)) return [];
    const out = [];
    for (const L of arr) {
      const o = sLayer(L, budget, depth);
      if (o) out.push(o);
    }
    return out;
  }
  function sBg(bg) {
    if (typeof bg === 'string') bg = { color: bg };
    if (!bg || typeof bg !== 'object') bg = {};
    const g = sColors(bg.gradient, 4);
    return {
      color: sColor(bg.color, '$bg'),
      gradient: g.length >= 2 ? g : null,
      angle: sNum(bg.angle, 135, -360, 360),
      radial: !!bg.radial,
      pattern: sEnum(bg.pattern, ['none', 'grid', 'dots', 'lines', 'rays'], 'none'),
      patternColor: sColor(bg.patternColor, '$ink'),
      patternOpacity: sNum(bg.patternOpacity, 0.07, 0, 1),
      vignette: !!bg.vignette,
    };
  }

  /** Nettoie et borne une scène venue de l'extérieur. Lève une erreur si elle est inutilisable. */
  function sanitizeScene(raw, W, H, dur) {
    if (!raw || typeof raw !== 'object' || Array.isArray(raw)) throw new Error('La scène reçue n’est pas un objet JSON.');
    const sc = { v: 1, w: Math.round(sNum(raw.w, W, 200, 8000)), h: Math.round(sNum(raw.h, H, 200, 8000)), dur: sNum(raw.dur, dur, 0.2, 600) };
    sc.bg = sBg(raw.bg);
    sc.layers = sLayers(raw.layers, { n: 0 }, 0);
    sc.camera = sTweens(raw.camera, CAM_KEYS);
    if (!sc.layers.length) throw new Error('La scène reçue ne contient aucun élément affichable.');
    return sc;
  }

  /* ---------- Outils de dessin ---------- */
  const col = (c, th) => {
    if (!c) return null;
    if (c[0] === '$') return th[c.slice(1)] || th.ink;
    return c;
  };
  function rnd(seed, i, k) {
    let h = (Math.imul(seed + 1, 374761393) + Math.imul(i + 1, 668265263) + Math.imul(k + 1, 2246822519)) | 0;
    h = Math.imul(h ^ (h >>> 13), 1274126177);
    h ^= h >>> 16;
    return (h >>> 0) / 4294967296;
  }
  function rr(ctx, x, y, w, h, r) {
    r = Math.max(0, Math.min(r, Math.abs(w) / 2, Math.abs(h) / 2));
    ctx.beginPath();
    if (r <= 0) {
      ctx.rect(x, y, w, h);
    } else if (ctx.roundRect) {
      ctx.roundRect(x, y, w, h, r);
    } else {
      ctx.moveTo(x + r, y);
      ctx.arcTo(x + w, y, x + w, y + h, r);
      ctx.arcTo(x + w, y + h, x, y + h, r);
      ctx.arcTo(x, y + h, x, y, r);
      ctx.arcTo(x, y, x + w, y, r);
      ctx.closePath();
    }
  }
  const fmtNum = (v, dec) => {
    const s = Math.abs(v).toFixed(dec);
    const [i, d] = s.split('.');
    const grouped = i.replace(/\B(?=(\d{3})+(?!\d))/g, ' ');
    return (v < 0 ? '−' : '') + grouped + (d ? ',' + d : '');
  };

  /* Effets d'apparition : p va de 0 (invisible) à 1 (en place). */
  function fxMod(spec, p, dist, leaving) {
    const m = { dx: 0, dy: 0, sc: 1, rot: 0, al: 1, wipe: 1, prog: 1 };
    if (!spec || p >= 1) return m;
    p = clamp(p, 0, 1);
    const e = (E[spec.ease] || (leaving ? E.in : E.out))(p);
    const d = spec.dist != null ? spec.dist : dist;
    const dir = leaving ? -1 : 1;
    switch (spec.fx) {
      case 'fade': m.al = p; break;
      case 'pop': m.sc = Math.max(0, leaving ? e : E['out-back'](p)); m.al = Math.min(1, p * 3); break;
      case 'zoom': m.sc = lerp(0.55, 1, e); m.al = Math.min(1, p * 2); break;
      case 'slide-up': m.dy = (1 - e) * d * dir; m.al = Math.min(1, p * 2.2); break;
      case 'slide-down': m.dy = -(1 - e) * d * dir; m.al = Math.min(1, p * 2.2); break;
      case 'slide-left': m.dx = (1 - e) * d * dir; m.al = Math.min(1, p * 2.2); break;
      case 'slide-right': m.dx = -(1 - e) * d * dir; m.al = Math.min(1, p * 2.2); break;
      case 'drop': m.dy = -(1 - (leaving ? e : bounce(p))) * d * 5; m.al = Math.min(1, p * 4); break;
      case 'spin': m.rot = (1 - e) * -160; m.sc = e; m.al = Math.min(1, p * 2); break;
      case 'wipe': m.wipe = e; break;
      case 'type': m.prog = p; break;
      case 'draw': m.prog = (E[spec.ease] || E['in-out'])(p); break;
    }
    return m;
  }

  /* ---------- Mise en page du texte (mise en cache par calque) ---------- */
  let fontEpoch = 0;
  const layoutCache = new WeakMap();
  const supportsLS = typeof CanvasRenderingContext2D !== 'undefined' && 'letterSpacing' in CanvasRenderingContext2D.prototype;

  function setFont(ctx, L, size) {
    ctx.font = `${Math.round(L.weight)} ${size}px ${FONTS[L.font] || FONTS.display}`;
    if (supportsLS) ctx.letterSpacing = (L.ls || 0) + 'px';
  }
  function layoutText(ctx, L, text, size, maxw) {
    const key = `${fontEpoch}|${text}|${size}|${maxw}|${L.font}|${L.weight}|${L.ls}|${L.split}`;
    const hit = layoutCache.get(L);
    if (hit && hit.key === key) return hit;
    setFont(ctx, L, size);
    const lines = [];
    for (const para of text.split('\n')) {
      const words = para.split(/[ \t]+/).filter(Boolean); /* les espaces insécables restent soudées */
      let cur = '';
      for (const w of words) {
        const tryLine = cur ? cur + ' ' + w : w;
        if (cur && ctx.measureText(tryLine).width > maxw) {
          lines.push(cur);
          cur = w;
        } else cur = tryLine;
      }
      lines.push(cur);
    }
    const out = { key, lines: [], lineH: size * L.lh, maxW: 0, nUnits: 0 };
    for (const line of lines) {
      const w = ctx.measureText(line).width;
      const units = [];
      if (L.split === 'word') {
        const ws = line.split(' ');
        let acc = '';
        for (const word of ws) {
          const x = acc ? ctx.measureText(acc + ' ').width : 0;
          units.push({ text: word, x, w: ctx.measureText(word).width });
          acc = acc ? acc + ' ' + word : word;
        }
      } else if (L.split === 'char') {
        const chars = Array.from(line);
        let acc = '';
        for (const ch of chars) {
          const x = ctx.measureText(acc).width;
          if (ch.trim()) units.push({ text: ch, x, w: ctx.measureText(ch).width });
          acc += ch;
        }
      } else {
        units.push({ text: line, x: 0, w });
      }
      out.lines.push({ text: line, w, units });
      out.maxW = Math.max(out.maxW, w);
      out.nUnits += units.length;
    }
    out.totalH = out.lineH * out.lines.length;
    layoutCache.set(L, out);
    return out;
  }

  function drawText(ctx, L, text, P, t, env, mIn) {
    const th = env.theme;
    const size = P.size;
    const maxw = L.maxw || env.sw * 0.86;
    const lay = layoutText(ctx, L, L.upper ? text.toUpperCase() : text, size, maxw);
    setFont(ctx, L, size);
    ctx.textBaseline = 'middle';
    ctx.textAlign = 'left';
    const fill = col(L.color, th);
    const stroke = col(L.stroke, th);
    const bg = col(L.bg, th);
    const dist = env.unit * 90;
    const perUnit = L.split !== 'none' && L.in && !['wipe', 'type', 'draw'].includes(L.in.fx);
    const typing = L.in && L.in.fx === 'type' && mIn.prog < 1;
    const totalChars = typing ? lay.lines.reduce((n, l) => n + Array.from(l.text).length, 0) : 0;
    let charBudget = typing ? Math.floor(totalChars * mIn.prog) : Infinity;
    let ui = 0;
    const y0 = -lay.totalH / 2 + lay.lineH / 2;

    lay.lines.forEach((line, li) => {
      const lx = L.align === 'left' ? 0 : L.align === 'right' ? -line.w : -line.w / 2;
      const ly = y0 + li * lay.lineH;
      if (bg && line.w > 0) {
        const padX = size * 0.22, padY = size * 0.1;
        const reveal = perUnit ? clamp((t - L.t0) / L.in.dur, 0, 1) : 1;
        ctx.save();
        ctx.globalAlpha *= reveal;
        ctx.fillStyle = bg;
        rr(ctx, lx - padX, ly - (size * 1.06) / 2 - padY, line.w + padX * 2, size * 1.06 + padY * 2, size * 0.16);
        ctx.fill();
        ctx.restore();
      }
      const paint = (str, x, y) => {
        if (stroke && L.sw > 0) {
          ctx.lineJoin = 'round';
          ctx.lineWidth = L.sw;
          ctx.strokeStyle = stroke;
          ctx.strokeText(str, x, y);
        }
        ctx.fillStyle = fill;
        ctx.fillText(str, x, y);
      };
      if (typing) {
        const chars = Array.from(line.text);
        const shown = chars.slice(0, Math.max(0, charBudget)).join('');
        charBudget -= chars.length;
        if (shown) paint(shown, lx, ly);
        if (charBudget <= 0 && charBudget > -chars.length - 1 && Math.floor(t * 4) % 2 === 0) {
          ctx.fillStyle = fill;
          ctx.fillRect(lx + ctx.measureText(shown).width + size * 0.06, ly - size * 0.45, Math.max(3, size * 0.07), size * 0.9);
        }
        return;
      }
      if (!perUnit) {
        paint(line.text, lx, ly);
        return;
      }
      for (const u of line.units) {
        const p = clamp((t - L.t0 - ui * L.stagger) / L.in.dur, 0, 1);
        ui++;
        if (p <= 0) continue;
        const m = fxMod(L.in, p, dist, false);
        ctx.save();
        ctx.globalAlpha *= m.al;
        ctx.translate(lx + u.x + u.w / 2 + m.dx, ly + m.dy);
        if (m.rot) ctx.rotate((m.rot * Math.PI) / 180);
        if (m.sc !== 1) ctx.scale(m.sc, m.sc);
        paint(u.text, -u.w / 2, 0);
        ctx.restore();
      }
    });
    return lay;
  }

  /* ---------- Graphiques ---------- */
  function drawChart(ctx, L, P, t, env) {
    const th = env.theme;
    const n = L.data.length;
    const p = clamp((t - L.t0) / L.dur, 0, 1);
    const cols = L.colors.length ? L.colors : ['$accent', '$accent2', '$accent3'];
    const ink = col(L.ink, th);
    const W = P.w, H = P.h;
    const fs = L.size || Math.max(20, Math.min(W / n / 4.2, H * 0.085));
    ctx.textBaseline = 'middle';
    ctx.textAlign = 'center';
    if (supportsLS) ctx.letterSpacing = '0px';
    const x0 = -W / 2;
    const labH = fs * 2;
    const yb = H / 2 - labH;

    if (L.kind === 'donut') {
      const total = L.data.reduce((s, d) => s + Math.max(0, d.value), 0) || 1;
      const R = Math.min(W, H) / 2;
      const thick = R * 0.3;
      const sweep = E['in-out'](p) * TAU;
      let a = -Math.PI / 2;
      ctx.lineCap = 'butt';
      ctx.lineWidth = thick;
      ctx.save();
      ctx.globalAlpha *= 0.14;
      ctx.strokeStyle = ink;
      ctx.beginPath();
      ctx.arc(0, 0, R - thick / 2, 0, TAU);
      ctx.stroke();
      ctx.restore();
      L.data.forEach((d, i) => {
        const span = (Math.max(0, d.value) / total) * TAU;
        const end = Math.min(a + span, -Math.PI / 2 + sweep);
        if (end > a) {
          ctx.strokeStyle = col(d.color || cols[i % cols.length], th);
          ctx.beginPath();
          ctx.arc(0, 0, R - thick / 2, a, end);
          ctx.stroke();
        }
        a += span;
      });
      if (L.center) {
        ctx.fillStyle = ink;
        ctx.font = `800 ${R * 0.42}px ${FONTS.display}`;
        ctx.fillText(L.center, 0, R * 0.02);
      }
      return;
    }

    const vals = L.data.map((d) => d.value);
    const max = Math.max(...vals, 1e-9);
    const min = Math.min(0, ...vals);
    const top = L.showValues ? fs * 1.9 : fs * 0.4;
    const ph = H - labH - top;
    ctx.save();
    ctx.globalAlpha *= 0.3;
    ctx.strokeStyle = ink;
    ctx.lineWidth = Math.max(2, fs * 0.09);
    ctx.beginPath();
    ctx.moveTo(x0, yb);
    ctx.lineTo(x0 + W, yb);
    ctx.stroke();
    ctx.restore();

    if (L.kind === 'bars') {
      const slot = W / n;
      const bw = Math.min(slot * 0.62, H * 0.45);
      L.data.forEach((d, i) => {
        const pi = E.out(clamp(p * 1.6 - (i / n) * 0.6, 0, 1));
        const bh = ph * (Math.max(0, d.value) / max) * pi;
        const cx = x0 + slot * (i + 0.5);
        ctx.fillStyle = col(d.color || cols[i % cols.length], th);
        rr(ctx, cx - bw / 2, yb - bh, bw, bh, Math.min(bw * 0.16, 16));
        ctx.fill();
        ctx.save();
        ctx.globalAlpha *= Math.min(1, pi * 2.5);
        ctx.fillStyle = ink;
        ctx.font = `600 ${fs}px ${FONTS.sans}`;
        ctx.fillText(d.label, cx, yb + labH * 0.56);
        if (L.showValues) {
          ctx.font = `800 ${fs * 1.12}px ${FONTS.display}`;
          ctx.fillText(fmtNum(d.value * pi, Number.isInteger(d.value) ? 0 : 1) + L.unit, cx, yb - bh - fs * 0.85);
        }
        ctx.restore();
      });
      return;
    }

    /* courbe */
    const pts = L.data.map((d, i) => [x0 + (n === 1 ? W / 2 : (i / (n - 1)) * W), yb - ph * ((d.value - min) / (max - min || 1))]);
    let len = 0;
    for (let i = 1; i < pts.length; i++) len += Math.hypot(pts[i][0] - pts[i - 1][0], pts[i][1] - pts[i - 1][1]);
    const pe = E['in-out'](p);
    const xr = x0 + W * pe;
    const c1 = col(cols[0], th);
    ctx.save();
    ctx.beginPath();
    ctx.rect(x0 - 40, -H / 2 - 40, xr - x0 + 40, H + 80);
    ctx.clip();
    ctx.beginPath();
    ctx.moveTo(pts[0][0], yb);
    pts.forEach((q) => ctx.lineTo(q[0], q[1]));
    ctx.lineTo(pts[pts.length - 1][0], yb);
    ctx.closePath();
    ctx.globalAlpha *= 0.16;
    ctx.fillStyle = c1;
    ctx.fill();
    ctx.restore();
    ctx.save();
    ctx.strokeStyle = c1;
    ctx.lineWidth = Math.max(5, fs * 0.28);
    ctx.lineJoin = 'round';
    ctx.lineCap = 'round';
    ctx.setLineDash([len * pe, len + 10]);
    ctx.beginPath();
    pts.forEach((q, i) => (i ? ctx.lineTo(q[0], q[1]) : ctx.moveTo(q[0], q[1])));
    ctx.stroke();
    ctx.restore();
    pts.forEach((q, i) => {
      const reached = n === 1 ? pe : clamp((pe - i / (n - 1)) * (n - 1) * 1.5 + 0.2, 0, 1);
      if (reached <= 0) return;
      const last = i === n - 1;
      ctx.save();
      ctx.globalAlpha *= reached;
      ctx.fillStyle = last ? col(cols[1] || cols[0], th) : c1;
      ctx.beginPath();
      ctx.arc(q[0], q[1], (last ? fs * 0.5 : fs * 0.3) * E['out-back'](reached), 0, TAU);
      ctx.fill();
      ctx.fillStyle = ink;
      ctx.font = `600 ${fs}px ${FONTS.sans}`;
      ctx.fillText(L.data[i].label, q[0], yb + labH * 0.56);
      if (L.showValues && (last || n <= 6)) {
        ctx.font = `800 ${fs * 1.05}px ${FONTS.display}`;
        ctx.fillText(fmtNum(L.data[i].value, Number.isInteger(L.data[i].value) ? 0 : 1) + L.unit, q[0], q[1] - fs * 1.15);
      }
      ctx.restore();
    });
  }

  /* ---------- Particules (déterministes : position = f(graine, index, temps)) ---------- */
  function drawParticles(ctx, L, t, env) {
    const W = env.sw, H = env.sh, u = env.unit * L.size;
    const tt = (t - L.t0) * L.speed;
    if (tt < 0) return;
    const cols = (L.colors.length ? L.colors : ['$accent', '$accent2', '$accent3', '$ink']).map((c) => col(c, env.theme));
    for (let i = 0; i < L.count; i++) {
      const r1 = rnd(L.seed, i, 1), r2 = rnd(L.seed, i, 2), r3 = rnd(L.seed, i, 3), r4 = rnd(L.seed, i, 4);
      const c = cols[i % cols.length];
      ctx.fillStyle = c;
      ctx.strokeStyle = c;
      if (L.burst || L.kind === 'sparks') {
        const life = 1.4 + r3 * 1.4;
        if (tt > life) continue;
        const a = r1 * TAU;
        const v = (0.25 + r2 * 0.75) * Math.min(W, H) * 0.95;
        const k = 2.2;
        const travel = (1 - Math.exp(-k * tt)) / k;
        const px = L.x + Math.cos(a) * v * travel;
        const py = L.y + Math.sin(a) * v * travel + (L.kind === 'sparks' ? 120 : 900) * u * tt * tt * 0.5;
        const al = clamp((life - tt) / 0.5, 0, 1);
        ctx.save();
        ctx.globalAlpha *= al;
        ctx.translate(px, py);
        if (L.kind === 'sparks') {
          ctx.rotate(a);
          ctx.lineWidth = 5 * u;
          ctx.lineCap = 'round';
          ctx.beginPath();
          ctx.moveTo(0, 0);
          ctx.lineTo(-(18 + r4 * 40) * u * (1 - tt / life), 0);
          ctx.stroke();
        } else {
          ctx.rotate(tt * (2 + r4 * 8) + r1 * 6);
          const s = (12 + r3 * 16) * u;
          ctx.fillRect(-s / 2, -s * 0.3, s, s * 0.6);
        }
        ctx.restore();
        continue;
      }
      switch (L.kind) {
        case 'confetti': {
          const fall = 0.16 + r3 * 0.2;
          const py = (((r2 + tt * fall) % 1.15) - 0.08) * H;
          const px = r1 * W + Math.sin(tt * 1.8 + r4 * TAU) * 34 * u;
          const s = (12 + r3 * 16) * u;
          ctx.save();
          ctx.translate(px, py);
          ctx.rotate(tt * (1.5 + r4 * 5) + r1 * 6);
          ctx.fillRect(-s / 2, -s * 0.3, s, s * 0.6);
          ctx.restore();
          break;
        }
        case 'snow':
        case 'dust': {
          const slow = L.kind === 'dust' ? 0.025 : 0.07;
          const py = (((r2 + tt * (slow + r3 * slow)) % 1.1) - 0.05) * H;
          const px = r1 * W + Math.sin(tt * 0.7 + r4 * TAU) * 50 * u;
          ctx.save();
          ctx.globalAlpha *= L.kind === 'dust' ? 0.25 + r4 * 0.35 : 0.5 + r4 * 0.5;
          ctx.beginPath();
          ctx.arc(px, py, (3 + r3 * 7) * u, 0, TAU);
          ctx.fill();
          ctx.restore();
          break;
        }
        case 'bubbles': {
          const py = (1.05 - ((r2 + tt * (0.06 + r3 * 0.1)) % 1.15)) * H;
          const px = r1 * W + Math.sin(tt * 1.1 + r4 * TAU) * 40 * u;
          ctx.save();
          ctx.globalAlpha *= 0.5;
          ctx.lineWidth = 3 * u;
          ctx.beginPath();
          ctx.arc(px, py, (10 + r3 * 34) * u, 0, TAU);
          ctx.stroke();
          ctx.restore();
          break;
        }
        case 'stars': {
          ctx.save();
          ctx.globalAlpha *= 0.25 + 0.75 * (0.5 + 0.5 * Math.sin(tt * (1 + r3 * 3) + r4 * TAU));
          ctx.beginPath();
          ctx.arc(r1 * W, r2 * H, (2 + r3 * 5) * u, 0, TAU);
          ctx.fill();
          ctx.restore();
          break;
        }
        case 'rain': {
          const py = (((r2 + tt * (0.9 + r3 * 0.6)) % 1.2) - 0.1) * H;
          const px = r1 * W * 1.2 - py * 0.18;
          ctx.save();
          ctx.globalAlpha *= 0.45;
          ctx.lineWidth = 3 * u;
          ctx.lineCap = 'round';
          ctx.beginPath();
          ctx.moveTo(px, py);
          ctx.lineTo(px - 10 * u, py + 56 * u);
          ctx.stroke();
          ctx.restore();
          break;
        }
      }
    }
  }

  /* ---------- Formes ---------- */
  const pathCache = new Map();
  let svgProbe = null;
  function pathInfo(d) {
    let hit = pathCache.get(d);
    if (hit) return hit;
    hit = { p2d: null, len: 0 };
    try {
      hit.p2d = new Path2D(d);
      if (!svgProbe) {
        const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
        svg.setAttribute('width', '0');
        svg.setAttribute('height', '0');
        svg.setAttribute('aria-hidden', 'true');
        svg.style.cssText = 'position:absolute;width:0;height:0;overflow:hidden';
        svgProbe = document.createElementNS('http://www.w3.org/2000/svg', 'path');
        svg.appendChild(svgProbe);
        document.body.appendChild(svg);
      }
      svgProbe.setAttribute('d', d);
      hit.len = svgProbe.getTotalLength() || 0;
    } catch (e) {
      hit.p2d = null;
    }
    if (pathCache.size > 400) pathCache.clear();
    pathCache.set(d, hit);
    return hit;
  }
  function paintShape(ctx, L, th, path, prog, len) {
    const fill = col(L.fill, th), stroke = col(L.stroke, th);
    const drawing = prog < 1;
    if (fill && fill !== 'transparent') {
      ctx.save();
      if (drawing) ctx.globalAlpha *= stroke ? clamp((prog - 0.75) * 4, 0, 1) : prog;
      ctx.fillStyle = fill;
      path ? ctx.fill(path) : ctx.fill();
      ctx.restore();
    }
    if (stroke && L.sw > 0) {
      ctx.strokeStyle = stroke;
      ctx.lineWidth = L.sw;
      ctx.lineJoin = 'round';
      ctx.lineCap = 'round';
      if (drawing && len > 0) ctx.setLineDash([len * prog, len + 10]);
      path ? ctx.stroke(path) : ctx.stroke();
      ctx.setLineDash([]);
    }
  }

  function drawLine(ctx, L, th, prog) {
    const pts = L.points;
    let len = 0;
    for (let i = 1; i < pts.length; i++) len += Math.hypot(pts[i][0] - pts[i - 1][0], pts[i][1] - pts[i - 1][1]);
    ctx.strokeStyle = col(L.stroke, th);
    ctx.lineWidth = L.sw;
    ctx.lineJoin = 'round';
    ctx.lineCap = 'round';
    ctx.beginPath();
    ctx.moveTo(pts[0][0], pts[0][1]);
    if (L.smooth && pts.length > 2) {
      for (let i = 1; i < pts.length - 1; i++) {
        const mx = (pts[i][0] + pts[i + 1][0]) / 2, my = (pts[i][1] + pts[i + 1][1]) / 2;
        ctx.quadraticCurveTo(pts[i][0], pts[i][1], mx, my);
      }
      ctx.lineTo(pts[pts.length - 1][0], pts[pts.length - 1][1]);
    } else {
      for (let i = 1; i < pts.length; i++) ctx.lineTo(pts[i][0], pts[i][1]);
    }
    if (prog < 1) ctx.setLineDash([len * prog, len * 1.2 + 10]);
    else if (L.dash) ctx.setLineDash(L.dash);
    ctx.stroke();
    ctx.setLineDash([]);
    if (L.arrow && prog > 0.02) {
      /* pointe : placée à l'extrémité déjà tracée */
      let remain = len * prog, a = pts[0], b = pts[1];
      for (let i = 1; i < pts.length; i++) {
        const seg = Math.hypot(pts[i][0] - pts[i - 1][0], pts[i][1] - pts[i - 1][1]);
        a = pts[i - 1];
        b = pts[i];
        if (remain <= seg || i === pts.length - 1) {
          const f = seg ? clamp(remain / seg, 0, 1) : 1;
          b = [lerp(a[0], b[0], f), lerp(a[1], b[1], f)];
          break;
        }
        remain -= seg;
      }
      const ang = Math.atan2(b[1] - a[1], b[0] - a[0]);
      const s = L.sw * 3.2;
      ctx.fillStyle = col(L.stroke, th);
      ctx.save();
      ctx.translate(b[0], b[1]);
      ctx.rotate(ang);
      ctx.beginPath();
      ctx.moveTo(s * 0.55, 0);
      ctx.lineTo(-s * 0.75, -s * 0.72);
      ctx.lineTo(-s * 0.75, s * 0.72);
      ctx.closePath();
      ctx.fill();
      ctx.restore();
    }
  }

  /* ---------- Calque ---------- */
  function applyTweens(base, tweens, t, keys) {
    const P = {};
    for (const k of keys) if (base[k] != null) P[k] = base[k];
    for (const tw of tweens) {
      if (t < tw.t) break;
      const p = tw.dur <= 0 ? 1 : clamp((t - tw.t) / tw.dur, 0, 1);
      const e = E[tw.ease](p);
      for (const k in tw.to) {
        const from = P[k] != null ? P[k] : k === 'scale' || k === 'opacity' || k === 'arc' || k === 'zoom' ? 1 : 0;
        P[k] = lerp(from, tw.to[k], e);
      }
    }
    return P;
  }

  function drawLayer(ctx, L, t, env) {
    const end = L.t1 != null ? L.t1 : env.dur;
    if (t < L.t0 || t > end + 1e-6) return;
    const P = applyTweens(L, L.anim, t, TWEEN_KEYS);
    const dist = env.unit * 110;
    const mIn = L.in ? fxMod(L.in, (t - L.t0) / L.in.dur, dist, false) : fxMod(null, 1);
    const mOut = L.out ? fxMod(L.out, (end - t) / L.out.dur, dist, true) : fxMod(null, 1);
    let x = P.x + mOut.dx, y = P.y + mOut.dy;
    let sc = P.scale * mOut.sc, rot = P.rot + mOut.rot, al = P.opacity * mOut.al;
    const splitText = L.type === 'text' && L.split !== 'none' && L.in && !['wipe', 'type', 'draw'].includes(L.in.fx);
    if (!splitText) {
      x += mIn.dx;
      y += mIn.dy;
      sc *= mIn.sc;
      rot += mIn.rot;
      al *= mIn.al;
    }
    if (L.loop) {
      const per = L.loop.period || { float: 3, pulse: 1.6, wiggle: 1.2, spin: 6, blink: 1, shake: 0.12 }[L.loop.fx];
      const ph = ((t - L.t0) / per) * TAU;
      const amp = L.loop.amp;
      switch (L.loop.fx) {
        case 'float': y += Math.sin(ph) * (amp != null ? amp : 16 * env.unit); break;
        case 'pulse': sc *= 1 + Math.sin(ph) * (amp != null ? amp : 0.06); break;
        case 'wiggle': rot += Math.sin(ph) * (amp != null ? amp : 5); break;
        case 'spin': rot += ((t - L.t0) / per) * 360; break;
        case 'blink': al *= Math.sin(ph) > 0 ? 1 : 0.2; break;
        case 'shake': {
          const a = amp != null ? amp : 8 * env.unit, k = Math.floor((t - L.t0) / per);
          x += (rnd(3, k, 1) - 0.5) * 2 * a;
          y += (rnd(3, k, 2) - 0.5) * 2 * a;
          break;
        }
      }
    }
    if (al <= 0.001 || sc <= 0.0001) return;
    const th = env.theme;
    ctx.save();
    ctx.globalAlpha *= clamp(al, 0, 1);
    ctx.translate(x, y);
    if (rot) ctx.rotate((rot * Math.PI) / 180);
    if (sc !== 1) ctx.scale(sc, sc);
    if (L.shadow) {
      ctx.shadowColor = col(L.shadow.color, th);
      ctx.shadowBlur = L.shadow.blur * env.k;
      ctx.shadowOffsetX = L.shadow.x * env.k;
      ctx.shadowOffsetY = L.shadow.y * env.k;
    }
    const wipe = Math.min(mIn.wipe, mOut.wipe);
    const prog = Math.min(mIn.prog, mOut.prog);

    switch (L.type) {
      case 'text':
      case 'counter': {
        let text = L.text;
        if (L.type === 'counter') {
          const cp = E[L.ease](clamp((t - L.t0) / L.dur, 0, 1));
          text = L.prefix + fmtNum(lerp(L.from, L.to, cp), L.decimals) + L.suffix;
        }
        if (wipe < 1) {
          const maxw = L.maxw || env.sw * 0.86;
          const lay = layoutText(ctx, L, L.upper ? text.toUpperCase() : text, P.size, maxw);
          const bx = L.align === 'left' ? 0 : L.align === 'right' ? -lay.maxW : -lay.maxW / 2;
          const pad = P.size * 0.4;
          ctx.beginPath();
          ctx.rect(bx - pad, -lay.totalH / 2 - pad, (lay.maxW + pad * 2) * wipe, lay.totalH + pad * 2);
          ctx.clip();
        }
        drawText(ctx, L, text, P, t, env, mIn);
        break;
      }
      case 'emoji':
        ctx.font = `${P.size != null ? P.size : L.size}px ${EMOJI_FONT}`;
        if (supportsLS) ctx.letterSpacing = '0px';
        ctx.textAlign = 'center';
        ctx.textBaseline = 'middle';
        ctx.fillStyle = '#000';
        ctx.fillText(L.char, 0, (P.size != null ? P.size : L.size) * 0.04);
        break;
      case 'rect': {
        const w = P.w, h = P.h;
        const ox = -w * L.ax, oy = -h * L.ay;
        if (wipe < 1) {
          ctx.beginPath();
          ctx.rect(ox - 2, oy - 2, (w + 4) * wipe, h + 4);
          ctx.clip();
        }
        rr(ctx, ox, oy, w, h, P.r != null ? P.r : L.r);
        paintShape(ctx, L, th, null, prog, (w + h) * 2);
        break;
      }
      case 'circle': {
        const arc = P.arc != null ? P.arc : 1;
        ctx.beginPath();
        if (arc >= 1) ctx.arc(0, 0, P.r, 0, TAU);
        else ctx.arc(0, 0, P.r, -Math.PI / 2, -Math.PI / 2 + TAU * arc);
        paintShape(ctx, L, th, null, prog, TAU * P.r);
        break;
      }
      case 'poly': {
        const n = L.inner < 1 ? L.sides * 2 : L.sides;
        ctx.beginPath();
        for (let i = 0; i < n; i++) {
          const rad = L.inner < 1 && i % 2 ? P.r * L.inner : P.r;
          const a = -Math.PI / 2 + (i / n) * TAU;
          i ? ctx.lineTo(Math.cos(a) * rad, Math.sin(a) * rad) : ctx.moveTo(Math.cos(a) * rad, Math.sin(a) * rad);
        }
        ctx.closePath();
        paintShape(ctx, L, th, null, prog, n * P.r);
        break;
      }
      case 'line':
        drawLine(ctx, L, th, prog);
        break;
      case 'path': {
        const info = pathInfo(L.d);
        if (info.p2d) paintShape(ctx, L, th, info.p2d, prog, info.len);
        break;
      }
      case 'chart':
        drawChart(ctx, L, P, t, env);
        break;
      case 'particles':
        ctx.translate(-x, -y);
        drawParticles(ctx, L, t, env);
        break;
      case 'image': {
        const a = env.assets && env.assets[L.asset];
        const w = P.w, h = P.h;
        ctx.save();
        rr(ctx, -w / 2, -h / 2, w, h, L.r);
        if (a && a.img) {
          const ir = a.w / a.h, br = w / h;
          let dw = w, dh = h;
          if ((L.fit === 'contain') === ir > br) dh = w / ir;
          else dw = h * ir;
          if (L.fit === 'cover' || L.r > 0) ctx.clip();
          if (wipe < 1) {
            ctx.beginPath();
            ctx.rect(-w / 2, -h / 2, w * wipe, h);
            ctx.clip();
          }
          ctx.drawImage(a.img, -dw / 2, -dh / 2, dw, dh);
        } else {
          ctx.setLineDash([18, 14]);
          ctx.lineWidth = 4;
          ctx.strokeStyle = th.muted;
          ctx.stroke();
          ctx.setLineDash([]);
          ctx.fillStyle = th.muted;
          ctx.font = `500 ${Math.max(22, Math.min(w, h) * 0.08)}px ${FONTS.mono}`;
          ctx.textAlign = 'center';
          ctx.textBaseline = 'middle';
          ctx.fillText('@' + (L.asset || 'image'), 0, 0);
        }
        ctx.restore();
        break;
      }
      case 'group':
        for (const child of L.layers) drawLayer(ctx, child, t, env);
        break;
    }
    ctx.restore();
  }

  /* ---------- Fond ---------- */
  function drawBg(ctx, bg, t, env, CW, CH) {
    const th = env.theme;
    if (bg.gradient) {
      let g;
      if (bg.radial) {
        g = ctx.createRadialGradient(CW / 2, CH / 2, 0, CW / 2, CH / 2, Math.hypot(CW, CH) / 2);
      } else {
        const a = (bg.angle * Math.PI) / 180;
        const dx = Math.sin(a) * CW * 0.5, dy = -Math.cos(a) * CH * 0.5;
        g = ctx.createLinearGradient(CW / 2 - dx, CH / 2 - dy, CW / 2 + dx, CH / 2 + dy);
      }
      bg.gradient.forEach((c, i) => g.addColorStop(i / (bg.gradient.length - 1), col(c, th)));
      ctx.fillStyle = g;
    } else {
      ctx.fillStyle = col(bg.color, th);
    }
    ctx.fillRect(0, 0, CW, CH);
    if (bg.pattern !== 'none') {
      const u = (Math.min(CW, CH) / 1080);
      ctx.save();
      ctx.globalAlpha = bg.patternOpacity;
      ctx.strokeStyle = ctx.fillStyle = col(bg.patternColor, th);
      if (bg.pattern === 'grid') {
        const step = 108 * u, off = (t * 10 * u) % step;
        ctx.lineWidth = Math.max(1, 2 * u);
        ctx.beginPath();
        for (let x = -step + off; x < CW + step; x += step) { ctx.moveTo(x, 0); ctx.lineTo(x, CH); }
        for (let y = -step + off; y < CH + step; y += step) { ctx.moveTo(0, y); ctx.lineTo(CW, y); }
        ctx.stroke();
      } else if (bg.pattern === 'dots') {
        const step = 72 * u, off = (t * 8 * u) % step;
        for (let x = -step + off; x < CW + step; x += step)
          for (let y = -step; y < CH + step; y += step) { ctx.beginPath(); ctx.arc(x, y + off * 0.5, 4 * u, 0, TAU); ctx.fill(); }
      } else if (bg.pattern === 'lines') {
        const step = 64 * u, off = (t * 14 * u) % step;
        ctx.lineWidth = 14 * u;
        ctx.beginPath();
        for (let x = -CH - step + off; x < CW + step; x += step) { ctx.moveTo(x, CH); ctx.lineTo(x + CH, 0); }
        ctx.stroke();
      } else if (bg.pattern === 'rays') {
        const R = Math.hypot(CW, CH);
        ctx.translate(CW / 2, CH / 2);
        ctx.rotate(t * 0.08);
        for (let i = 0; i < 16; i++) {
          ctx.beginPath();
          ctx.moveTo(0, 0);
          ctx.arc(0, 0, R, (i / 16) * TAU, ((i + 0.5) / 16) * TAU);
          ctx.closePath();
          ctx.fill();
        }
      }
      ctx.restore();
    }
    if (bg.vignette) {
      const g = ctx.createRadialGradient(CW / 2, CH / 2, Math.min(CW, CH) * 0.35, CW / 2, CH / 2, Math.hypot(CW, CH) * 0.62);
      g.addColorStop(0, 'rgba(0,0,0,0)');
      g.addColorStop(1, 'rgba(0,0,0,0.42)');
      ctx.fillStyle = g;
      ctx.fillRect(0, 0, CW, CH);
    }
  }

  /**
   * Dessine la scène à l'instant t (secondes depuis le début du bloc).
   * dur : durée réelle du bloc. Si elle diffère de la durée prévue à la création (scene.dur),
   * la chorégraphie est étirée en proportion.
   */
  function renderScene(ctx, scene, t, dur, opt) {
    const CW = opt.W, CH = opt.H;
    const th = opt.theme || THEMES.minuit;
    const ref = scene.dur || dur;
    const ts = dur > 0 ? clamp(t, 0, dur) * (ref / dur) : 0;
    const k = Math.min(CW / scene.w, CH / scene.h);
    const env = { theme: th, sw: scene.w, sh: scene.h, unit: Math.min(scene.w, scene.h) / 1080, dur: ref, assets: opt.assets, k };
    ctx.save();
    ctx.globalAlpha = 1;
    drawBg(ctx, scene.bg, ts, env, CW, CH);
    ctx.translate((CW - scene.w * k) / 2, (CH - scene.h * k) / 2);
    ctx.scale(k, k);
    if (scene.camera && scene.camera.length) {
      const C = applyTweens({ zoom: 1, x: scene.w / 2, y: scene.h / 2, rot: 0 }, scene.camera, ts, CAM_KEYS);
      ctx.translate(scene.w / 2, scene.h / 2);
      ctx.scale(Math.max(0.05, C.zoom), Math.max(0.05, C.zoom));
      if (C.rot) ctx.rotate((C.rot * Math.PI) / 180);
      ctx.translate(-C.x, -C.y);
    }
    for (const L of scene.layers) {
      try {
        drawLayer(ctx, L, ts, env);
      } catch (e) {
        /* un calque défectueux ne doit pas faire tomber l'image */
      }
    }
    ctx.restore();
  }

  /* ---------- Sous-titres ---------- */
  const capCache = new Map();
  function captionChunks(text) {
    let hit = capCache.get(text);
    if (hit) return hit;
    const words = text.replace(/\s+/g, ' ').trim().split(' ').filter(Boolean);
    const chunks = [];
    let cur = [];
    let len = 0;
    for (const w of words) {
      if (cur.length && (cur.length >= 4 || len + w.length > 24)) {
        chunks.push(cur.join(' '));
        cur = [];
        len = 0;
      }
      cur.push(w);
      len += w.length + 1;
      if (/[.!?…:;]$/.test(w)) {
        chunks.push(cur.join(' '));
        cur = [];
        len = 0;
      }
    }
    if (cur.length) chunks.push(cur.join(' '));
    const total = chunks.reduce((s, c) => s + c.length + 6, 0) || 1;
    let acc = 0;
    hit = chunks.map((c) => {
      const a = acc / total;
      acc += c.length + 6;
      return { text: c, a, b: acc / total };
    });
    if (capCache.size > 300) capCache.clear();
    capCache.set(text, hit);
    return hit;
  }
  function drawCaptions(ctx, text, t, dur, W, H) {
    if (!text || !text.trim() || dur <= 0) return;
    const chunks = captionChunks(text);
    const p = clamp(t / dur, 0, 0.9999);
    const c = chunks.find((q) => p >= q.a && p < q.b);
    if (!c) return;
    const local = (p - c.a) * dur;
    const u = Math.min(W, H) / 1080;
    const size = 62 * u;
    const pop = E['out-back'](clamp(local / 0.18, 0, 1));
    ctx.save();
    ctx.font = `800 ${size}px ${FONTS.display}`;
    if (supportsLS) ctx.letterSpacing = '0px';
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    const w = ctx.measureText(c.text).width;
    const cy = H * (H > W ? 0.74 : 0.86);
    ctx.translate(W / 2, cy);
    ctx.scale(0.86 + 0.14 * pop, 0.86 + 0.14 * pop);
    ctx.globalAlpha = Math.min(1, local / 0.08);
    ctx.fillStyle = 'rgba(8,10,18,0.82)';
    rr(ctx, -w / 2 - size * 0.42, -size * 0.72, w + size * 0.84, size * 1.44, size * 0.3);
    ctx.fill();
    ctx.fillStyle = '#FFFFFF';
    ctx.fillText(c.text, 0, size * 0.03);
    ctx.restore();
  }

  /* ---------- Montage : enchaîne les blocs, applique transitions et sous-titres ---------- */
  const TRANSITION_DUR = 0.4;
  let scratch = null;
  function getScratch(W, H) {
    if (!scratch) scratch = document.createElement('canvas');
    if (scratch.width !== W || scratch.height !== H) {
      scratch.width = W;
      scratch.height = H;
    }
    return scratch;
  }
  /** blocks : [{ scene, start, dur, text }] triés ; retourne l'index du bloc affiché. */
  function renderTimeline(ctx, tl, t, opt) {
    const W = opt.W, H = opt.H;
    const blocks = tl.blocks;
    if (!blocks.length) {
      ctx.fillStyle = (opt.theme || THEMES.minuit).bg;
      ctx.fillRect(0, 0, W, H);
      return -1;
    }
    let i = blocks.length - 1;
    for (let j = 0; j < blocks.length; j++) {
      if (t < blocks[j].start + blocks[j].dur) { i = j; break; }
    }
    const b = blocks[i];
    const lt = clamp(t - b.start, 0, b.dur);
    const tr = tl.transition || 'cut';
    const td = Math.min(TRANSITION_DUR, b.dur * 0.4);
    if (tr !== 'cut' && i > 0 && lt < td && blocks[i - 1].scene && b.scene) {
      const prev = blocks[i - 1];
      const p = lt / td, e = E['in-out'](p);
      const sc = getScratch(W, H);
      const sx = sc.getContext('2d');
      renderScene(sx, prev.scene, prev.dur, prev.dur, opt);
      if (tr === 'slide') {
        ctx.drawImage(sc, -e * W, 0);
        ctx.save();
        ctx.translate((1 - e) * W, 0);
        ctx.beginPath();
        ctx.rect(0, 0, W, H);
        ctx.clip();
        renderScene(ctx, b.scene, lt, b.dur, opt);
        ctx.restore();
      } else {
        renderScene(ctx, b.scene, lt, b.dur, opt);
        ctx.save();
        ctx.globalAlpha = 1 - e;
        ctx.drawImage(sc, 0, 0);
        ctx.restore();
      }
    } else if (b.scene) {
      renderScene(ctx, b.scene, lt, b.dur, opt);
    }
    if (tl.captions) drawCaptions(ctx, b.text, lt, b.dur, W, H);
    return i;
  }

  /** Charge les polices des vidéos avant un rendu qui doit être exact (export, vignettes). */
  async function loadFonts() {
    if (!document.fonts || !document.fonts.load) return;
    const wanted = ['800 48px "Bricolage Grotesque"', '600 48px "Bricolage Grotesque"', '600 48px "Instrument Sans"', '400 48px "Instrument Sans"', '400 48px "Instrument Serif"', '500 48px "DM Mono"'];
    try {
      await Promise.race([Promise.all(wanted.map((f) => document.fonts.load(f))), new Promise((r) => setTimeout(r, 3500))]);
    } catch (e) { /* les polices de secours prennent le relais */ }
    fontEpoch++;
  }

  B.Engine = { THEMES, FORMATS, FONTS, E, sanitizeScene, renderScene, renderTimeline, drawCaptions, loadFonts, clamp, lerp, rnd, TRANSITION_DUR };
})(window.Bobine);
