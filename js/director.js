/* Bobine — réalisateur local.
   Découpe un script en blocs et fabrique un brouillon de scène pour chaque bloc, sans IA et sans réseau :
   il repère les chiffres, les listes, les comparaisons, les questions, et choisit une mise en scène.
   Claude remplace ensuite ces brouillons par des animations sur mesure quand il est connecté. */
window.Bobine = window.Bobine || {};
(function (B) {
  'use strict';

  const STOP = new Set(('le la les un une des du de d l à au aux et ou mais donc or ni car que qui quoi dont où ce cet cette ces mon ma mes ton ta tes son sa ses notre nos votre vos leur leurs je tu il elle on nous vous ils elles me te se y en ne pas plus moins très trop tout tous toute toutes pour par sur sous dans avec sans chez vers entre est sont était sera être avoir a ont as ai avez fait faire comme si quand alors puis aussi encore déjà bien même cela ça c s n j t qu the a an and or but of to in on for with is are was be it this that you your we our they').split(' '));

  const EMOJI = [
    [/fus[ée]e|d[ée]coll|lancement|lancer|rocket|launch/, '🚀'], [/argent|euro|prix|payer|co[ûu]t|budget|salaire|revenu|money|€|\$/, '💰'],
    [/id[ée]e|astuce|conseil|idea|tip/, '💡'], [/temps|heure|minute|seconde|rapide|vite|time|fast|chrono/, '⏱️'],
    [/c(?:œ|oe)ur|aime|amour|adore|love/, '❤️'], [/feu|flamme|br[ûu]l|chaud|fire|hot/, '🔥'],
    [/cerveau|penser|pens[ée]e|m[ée]moire|brain|mind/, '🧠'], [/robot|\bia\b|\bai\b|intelligence artificielle|claude|algorithm/, '🤖'],
    [/vid[ée]o|film|cam[ée]ra|montage|tourn|clip|video/, '🎬'], [/micro|voix|podcast|parle|voice|audio/, '🎙️'],
    [/musique|chanson|m[ée]lodie|music|song/, '🎵'], [/t[ée]l[ée]phone|mobile|smartphone|appli|phone|app\b/, '📱'],
    [/ordinateur|\bpc\b|code|logiciel|site|web|navigateur|computer|software|browser/, '💻'], [/monde|plan[èe]te|terre|international|world|global/, '🌍'],
    [/livre|lire|apprend|[ée]cole|[ée]tud|cours|le[çc]on|book|learn|school/, '📚'], [/science|chimie|labo|exp[ée]rience|mol[ée]cule|science|lab/, '🧪'],
    [/physique|atome|quantique|physics|atom/, '⚛️'], [/math|calcul|[ée]quation|nombre/, '🧮'],
    [/[ée]toile|star|galaxie|espace|space/, '⭐'], [/attention|danger|erreur|pi[èe]ge|risque|warning|mistake/, '⚠️'],
    [/victoire|gagn|champion|record|troph[ée]e|r[ée]ussi|succ[èe]s|win|success/, '🏆'], [/cible|objectif|but\b|viser|target|goal/, '🎯'],
    [/cl[ée]|secret|key\b/, '🔑'], [/cadenas|s[ée]cur|priv[ée]|confidenti|lock|secur|privacy/, '🔒'],
    [/e-?mail|courriel|message|lettre|mail/, '✉️'], [/calendrier|date|semaine|mois|ann[ée]e|agenda|calendar|week|month|year/, '📅'],
    [/croissance|augment|hausse|grimpe|monte|progress|growth|increase/, '📈'], [/baisse|chute|diminu|recul|tombe|decrease|drop/, '📉'],
    [/manger|nourriture|cuisine|recette|repas|food|cook/, '🍳'], [/caf[ée]|coffee/, '☕'],
    [/sport|muscle|entra[îi]n|courir|fitness|workout/, '💪'], [/sant[ée]|m[ée]decin|docteur|h[ôo]pital|health|doctor/, '🩺'],
    [/dormir|sommeil|fatigu|sleep|tired/, '😴'], [/maison|logement|appartement|home|house/, '🏠'],
    [/voiture|route|conduire|car\b|drive/, '🚗'], [/avion|voyage|vacances|travel|flight/, '✈️'],
    [/soleil|[ée]t[ée]|sun|summer/, '☀️'], [/pluie|orage|rain|storm/, '🌧️'],
    [/arbre|nature|plante|for[êe]t|[ée]colog|tree|plant/, '🌱'], [/eau|oc[ée]an|mer\b|water|ocean/, '💧'],
    [/[ée]nergie|[ée]lectri|puissan|energy|power/, '⚡'], [/outil|r[ée]par|constru|bricol|tool|build/, '🛠️'],
    [/magie|magique|miracle|magic/, '✨'], [/cadeau|gratuit|offert|gift|free/, '🎁'],
    [/f[êe]te|bravo|f[ée]licit|c[ée]l[èe]br|party|congrat/, '🎉'], [/abonn|cloche|notif|subscribe|follow/, '🔔'],
    [/pouce|like|j'aime/, '👍'], [/[œo]il|voir|regard|observ|look|watch|see\b/, '👀'],
    [/bonjour|salut|bienvenue|hello|welcome/, '👋'], [/chat\b|chaton|cat\b/, '🐱'], [/chien|dog\b/, '🐶'],
    [/licorne|unicorn/, '🦄'], [/question|pourquoi|comment|why|how\b/, '❓'], [/[ée]crire|script|texte|stylo|write|text/, '✍️'],
    [/photo|image|picture/, '🖼️'], [/[ée]quipe|ensemble|groupe|team|together/, '🤝'], [/exporter|t[ée]l[ée]charg|export|download/, '📦'],
  ];

  const hash = (s) => {
    let h = 2166136261;
    for (let i = 0; i < s.length; i++) h = Math.imul(h ^ s.charCodeAt(i), 16777619);
    return h >>> 0;
  };
  const words = (s) => s.replace(/\s+/g, ' ').trim().split(' ').filter(Boolean);
  const clamp = (v, a, b) => (v < a ? a : v > b ? b : v);

  /** Découpe un script en blocs d'une à deux phrases, prêts à être mis en scène. */
  function splitScript(text) {
    const out = [];
    for (const para of String(text || '').split(/\n\s*\n|\r\n\s*\r\n/)) {
      const flat = para.replace(/\s+/g, ' ').trim();
      if (!flat) continue;
      const sentences = flat.match(/[^.!?…]+[.!?…]+["»”')]*|[^.!?…]+$/g) || [flat];
      let cur = '';
      for (let s of sentences) {
        s = s.trim();
        if (!s) continue;
        const n = words(s).length;
        if (n > 30) {
          /* phrase trop longue : on coupe aux virgules */
          if (cur) { out.push(cur); cur = ''; }
          let part = '';
          for (const piece of s.split(/(?<=[,;:])\s+/)) {
            if (part && words(part + ' ' + piece).length > 18) { out.push(part); part = piece; }
            else part = part ? part + ' ' + piece : piece;
          }
          if (part) out.push(part);
          continue;
        }
        if (cur && words(cur).length + n > 20) { out.push(cur); cur = s; }
        else if (cur) { cur += ' ' + s; if (words(cur).length >= 9) { out.push(cur); cur = ''; } }
        else if (n < 6) cur = s;
        else out.push(s);
      }
      if (cur) out.push(cur);
    }
    return out;
  }

  /** Durée de lecture à voix haute (environ 165 mots par minute), en secondes. */
  function estimateDur(text) {
    const n = words(String(text || '')).length;
    return Math.round(clamp(n / 2.75 + 0.6, 1.8, 40) * 10) / 10;
  }

  const EMOJI_RE = EMOJI.map(([re, e]) => [new RegExp('(?:^|[^\\p{L}])(?:' + re.source + ')', 'u'), e]);
  function pickEmoji(low) {
    let best = null, at = Infinity;
    for (const [re, e] of EMOJI_RE) {
      const m = re.exec(low);
      if (m && m.index < at) { at = m.index; best = e; }
    }
    return best;
  }
  /* Espaces insécables de la typographie française : « ? ! : ; » ne passent jamais seuls à la ligne. */
  const nb = (s) => s.replace(/ ([?!:;»])/g, '\u00A0$1').replace(/« /g, '«\u00A0');
  function keyPhrase(text, max) {
    const flat = text.replace(/\s+/g, ' ').trim();
    const clauses = flat.split(/(?<=[,;:.!?…])\s+|\s+[—–-]\s+/).map((c) => c.trim()).filter(Boolean);
    let best = clauses.find((c) => words(c).length >= 3 && words(c).length <= max) || clauses[0] || flat;
    const w = words(best);
    if (w.length > max) best = w.slice(0, max).join(' ') + '…';
    return best.replace(/[,;:]$/, '');
  }
  function keyword(text) {
    let best = '', score = -1;
    for (const raw of words(text)) {
      const w = raw.replace(/^[^\p{L}\p{N}]+|[^\p{L}\p{N}%€]+$/gu, '');
      if (w.length < 4 || STOP.has(w.toLowerCase())) continue;
      const sc = w.length + (/\d/.test(w) ? 6 : 0) + (/^[A-ZÀ-Ý]/.test(w) ? 1.5 : 0);
      if (sc > score) { score = sc; best = w; }
    }
    return best;
  }
  /* Taille de police qui fait tenir `text` sur `lines` lignes dans `maxw` px. */
  function fit(text, maxw, lines, min, max) {
    const longest = Math.max(1, ...words(text).map((w) => w.length));
    let best = min;
    for (let n = 1; n <= lines; n++) {
      const per = Math.max(longest, text.length / n + (n > 1 ? 2 : 0), 3);
      best = Math.max(best, Math.min(max, maxw / (per * 0.58)));
    }
    return Math.round(best);
  }
  const lineCount = (text, size, maxw) => Math.max(1, Math.ceil((text.length * 0.58 * size) / maxw));

  function findNumber(text) {
    const re = /(\d{1,3}(?:[ \u00A0\u202F.]\d{3})+|\d+)(?:[.,](\d{1,2}))?\s*(%|€|\$|k\b|M\b|x\b|fois|ans?|jours?|heures?|minutes?|min\b|secondes?|millions?|milliards?|abonnés|vues|personnes|euros?)?/gi;
    let m;
    while ((m = re.exec(text))) {
      const int = parseInt(m[1].replace(/[ \u00A0\u202F.]/g, ''), 10);
      if (!isFinite(int)) continue;
      const dec = m[2] ? m[2].length : 0;
      const value = dec ? parseFloat(int + '.' + m[2]) : int;
      if (value >= 1900 && value <= 2100 && !m[3] && !dec) continue; /* une année n'est pas une statistique */
      const unit = m[3] || '';
      const rest = (text.slice(0, m.index) + ' ' + text.slice(m.index + m[0].length)).replace(/\s+/g, ' ').replace(/^[\s,;:]+|[\s,;:]+$/g, '').trim();
      return { value, dec, unit, rest };
    }
    return null;
  }
  function findList(text) {
    const flat = text.replace(/\s+/g, ' ').trim();
    const colon = flat.split(/:\s+/);
    const body = colon.length > 1 ? colon.slice(1).join(': ') : flat;
    const items = body.split(/\s*[,;]\s*|\s+(?:et|puis|ensuite|enfin|and|then)\s+/i).map((s) => s.replace(/[.!?…]+$/, '').trim()).filter((s) => s && words(s).length <= 4);
    if (items.length < 3 || items.length > 5) return null;
    return { title: colon.length > 1 ? colon[0] : null, items };
  }
  function findVersus(text) {
    const m = text.match(/^(.{3,60}?)\s+(?:vs\.?|versus|contre|plut[ôo]t que|au lieu de|face à)\s+(.{3,60}?)[.!?…]*$/i);
    if (m) return { a: m[1].trim(), b: m[2].trim() };
    const m2 = text.match(/avant\s*[:,]?\s*(.{3,50}?)[.,;]\s*apr[èe]s\s*[:,]?\s*(.{3,50}?)[.!?…]*$/i);
    if (m2) return { a: m2[1].trim(), b: m2[2].trim(), labels: ['Avant', 'Après'] };
    return null;
  }

  const ACCENTS = ['$accent', '$accent2', '$accent3'];
  const BG_PATTERNS = ['grid', 'dots', 'none', 'lines', 'rays'];

  /**
   * Fabrique un brouillon de scène pour un bloc.
   * o : { text, desc, index, total, w, h, dur }
   */
  function draft(o) {
    const W = o.w, H = o.h, D = o.dur;
    const u = Math.min(W, H) / 1080;
    const tall = H > W * 1.2;
    const text = (o.text || '').trim() || (o.desc || '').trim() || 'Bloc ' + (o.index + 1);
    const low = ((o.desc || '') + ' ' + text).toLowerCase();
    const seed = hash(text + '|' + (o.desc || ''));
    const acc = ACCENTS[seed % 3], acc2 = ACCENTS[(seed + 1) % 3];
    const emoji = pickEmoji(low);
    const cx = W / 2, cy = H / 2;
    const mw = W * (tall ? 0.84 : 0.8);
    const layers = [];
    const bg = { gradient: ['$bg', '$bg2'], angle: [135, 160, 200, 110][seed % 4], pattern: BG_PATTERNS[(seed >> 3) % BG_PATTERNS.length], patternOpacity: 0.06 };
    const camera = [{ t: 0, dur: D, to: { zoom: 1.05 }, ease: 'linear' }];
    const scene = { w: W, h: H, dur: D, bg, layers, camera };
    const T = (text_, x, y, size, extra) => Object.assign({ type: 'text', text: nb(text_), x, y, size, maxw: mw }, extra || {});
    const fitT = (text_, maxw, lines, min, max) => fit(text_, maxw, tall ? lines + 2 : lines, min, max * (tall ? 1.12 : 1));

    const num = findNumber(text);
    const list = !num && findList(text);
    const versus = !num && !list && findVersus(text);
    const isQuestion = /\?\s*$/.test(text) && words(text).length <= 16;
    const isQuote = /^[«"“]/.test(text);
    const wantsChart = /graphique|courbe|croissance|augment|hausse|baisse|chute|[ée]volution|chart|growth/.test(low) && !num;
    const isOutro = o.total > 1 && o.index === o.total - 1 && /abonn|merci|bient[ôo]t|lien|commentaire|suiv|partage|subscribe|thanks/.test(low);

    if (num) {
      const symbol = /^(%|€|\$|x|k|M)$/i.test(num.unit);
      const shown = String(num.value).length + (symbol ? 1.4 : 0);
      const big = Math.round(clamp((mw / Math.max(3, shown)) * 1.3, 170 * u, 440 * u));
      const ny = cy - (tall ? 150 : 110) * u;
      const label = keyPhrase(num.rest || text, 9);
      layers.push({ type: 'circle', x: cx, y: ny, r: big * 0.9, fill: acc2, opacity: 0.14, in: { fx: 'pop', dur: 0.6 }, loop: { fx: 'pulse', amp: 0.04, period: 2.4 } });
      layers.push({ type: 'counter', x: cx, y: ny, size: big, from: 0, to: num.value, decimals: num.dec, suffix: symbol ? (num.unit === '%' ? '\u00A0%' : num.unit) : '', dur: Math.min(1.8, D * 0.5), color: acc, t0: 0.15, in: { fx: 'zoom', dur: 0.4 }, maxw: W * 0.98 });
      let y = ny + big * 0.62 + 30 * u;
      if (num.unit && !symbol) {
        const us = Math.round(clamp(big * 0.36, 60 * u, 150 * u));
        layers.push(T(num.unit, cx, y + us * 0.3, us, { t0: 0.45, split: 'char', stagger: 0.04, in: { fx: 'pop', dur: 0.35 } }));
        y += us * 1.25;
      }
      if (label) {
        const ls = fitT(label, mw, 2, 40 * u, 72 * u);
        layers.push(T(label, cx, y + ls * 0.7, ls, { font: 'sans', weight: 600, color: '$muted', t0: 0.7, in: { fx: 'slide-up', dur: 0.45 } }));
      }
      if (/record|bravo|f[ée]licit|succ[èe]s|gagn|atteint|d[ée]pass|million/.test(low)) layers.push({ type: 'particles', kind: 'confetti', burst: true, x: cx, y: ny, count: 110, t0: Math.min(1.7, D * 0.5), seed: seed % 97 });
      bg.pattern = 'dots';
      return scene;
    }

    if (list) {
      const items = list.items;
      const title = list.title ? keyPhrase(list.title, 7) : null;
      const size = Math.round(clamp(((H * (tall ? 0.46 : 0.6)) / items.length) * 0.56, 48 * u, 116 * u));
      const gap = size * 1.75;
      const left = tall ? W * 0.12 : W * 0.2;
      let y = cy - ((items.length - 1) * gap) / 2 + (title ? 70 * u : 0);
      if (title) layers.push(T(title, left, y - gap * 0.95, size * 0.72, { align: 'left', color: '$muted', font: 'mono', weight: 500, upper: true, ls: 2, in: { fx: 'fade', dur: 0.4 }, maxw: W - left * 1.4 }));
      items.forEach((it, i) => {
        const t0 = 0.3 + i * Math.min(0.55, (D * 0.6) / items.length);
        layers.push({ type: 'circle', x: left + size * 0.4, y, r: size * 0.42, fill: ACCENTS[i % 3], t0, in: { fx: 'pop', dur: 0.35 } });
        layers.push({ type: 'path', x: left + size * 0.4, y, d: 'M-0.2 0 L-0.05 0.16 L0.22 -0.16', scale: size, stroke: '$bg', sw: 0.09, fill: 'transparent', t0: t0 + 0.12, in: { fx: 'draw', dur: 0.3 } });
        layers.push(T(it, left + size * 1.25, y, size, { align: 'left', font: 'display', weight: 700, t0: t0 + 0.05, in: { fx: 'slide-left', dur: 0.4 }, maxw: W - left - size * 1.6 }));
        y += gap;
      });
      return scene;
    }

    if (versus) {
      const la = versus.labels ? versus.labels[0] : null, lb = versus.labels ? versus.labels[1] : null;
      const horizontal = !tall;
      const pa = horizontal ? { x: W * 0.25, y: cy, w: W * 0.5, h: H } : { x: cx, y: H * 0.25, w: W, h: H * 0.5 };
      const pb = horizontal ? { x: W * 0.75, y: cy, w: W * 0.5, h: H } : { x: cx, y: H * 0.75, w: W, h: H * 0.5 };
      layers.push({ type: 'rect', x: pb.x, y: pb.y, w: pb.w, h: pb.h, fill: acc, in: { fx: horizontal ? 'slide-left' : 'slide-up', dur: 0.5, dist: horizontal ? W * 0.5 : H * 0.5 }, t0: 0.5 });
      const sz = (s) => fitT(s, pa.w * 0.78, 2, 50 * u, 110 * u);
      if (la) layers.push(T(la, pa.x, pa.y - sz(versus.a) * 1.5, 40 * u, { font: 'mono', weight: 500, upper: true, color: '$muted', ls: 3, in: 'fade', t0: 0.2 }));
      layers.push(T(versus.a, pa.x, pa.y, sz(versus.a), { maxw: pa.w * 0.78, t0: 0.2, split: 'word', in: { fx: 'slide-up', dur: 0.45 } }));
      if (lb) layers.push(T(lb, pb.x, pb.y - sz(versus.b) * 1.5, 40 * u, { font: 'mono', weight: 500, upper: true, color: '$bg', ls: 3, in: 'fade', t0: 0.9 }));
      layers.push(T(versus.b, pb.x, pb.y, sz(versus.b), { maxw: pb.w * 0.78, color: '$bg', t0: 0.9, split: 'word', in: { fx: 'slide-up', dur: 0.45 } }));
      layers.push({ type: 'circle', x: cx, y: cy, r: 92 * u, fill: '$ink', t0: 1.3, in: { fx: 'pop', dur: 0.45 }, loop: { fx: 'pulse', amp: 0.05, period: 1.4 } });
      layers.push(T('VS', cx, cy, 78 * u, { color: '$bg', t0: 1.35, in: { fx: 'pop', dur: 0.4 } }));
      scene.camera = [];
      bg.gradient = null;
      bg.color = '$bg';
      bg.pattern = 'none';
      return scene;
    }

    if (isQuestion) {
      const q = text.replace(/\s*\?\s*$/, '');
      const size = fitT(q, mw, q.length > 34 ? 3 : 2, 60 * u, 132 * u);
      layers.push(T('?', tall ? cx : W * 0.82, tall ? H * 0.26 : cy, (tall ? 520 : 640) * u, { color: acc, opacity: 0.95, in: { fx: 'drop', dur: 0.8 }, loop: { fx: 'wiggle', amp: 7, period: 1.8 }, t0: 0.1 }));
      layers.push(T(q + ' ?', tall ? cx : W * 0.1, tall ? H * 0.6 : cy, size, { align: tall ? 'center' : 'left', maxw: tall ? mw : W * 0.6, split: 'word', t0: 0.35, in: { fx: 'slide-up', dur: 0.45 } }));
      return scene;
    }

    if (isQuote) {
      const q = text.replace(/^[«"“]\s*|\s*[»"”][.!?…]*$/g, '');
      const size = fitT(q, mw * 0.92, q.length > 60 ? 4 : 3, 60 * u, 132 * u);
      layers.push(T('«', W * 0.14, cy - lineCount(q, size, mw * 0.92) * size * 0.6 - 90 * u, 300 * u, { font: 'serif', color: acc, in: { fx: 'pop', dur: 0.5 }, opacity: 0.9 }));
      layers.push(T(q, cx, cy + 20 * u, size, { font: 'serif', weight: 400, maxw: mw * 0.92, lh: 1.18, split: 'line', t0: 0.3, in: { fx: 'slide-up', dur: 0.55 } }));
      layers.push({ type: 'rect', x: cx, y: cy + lineCount(q, size, mw * 0.92) * size * 0.62 + 70 * u, w: 220 * u, h: 8 * u, r: 4 * u, fill: acc, t0: 0.9, in: { fx: 'wipe', dur: 0.5 } });
      bg.pattern = 'none';
      return scene;
    }

    if (wantsChart) {
      const down = /baisse|chute|diminu|recul|tombe|decrease|drop/.test(low);
      const base = [12, 19, 17, 28, 36, 52];
      const data = (down ? base.slice().reverse() : base).map((v, i) => ({ label: String(i + 1), value: v }));
      const head = keyPhrase(text, 8);
      layers.push(T(head, cx, H * (tall ? 0.2 : 0.17), fitT(head, mw, 2, 54 * u, 104 * u), { split: 'word', in: { fx: 'slide-up', dur: 0.45 }, t0: 0.1 }));
      layers.push({ type: 'chart', kind: 'line', x: cx, y: H * (tall ? 0.58 : 0.6), w: W * (tall ? 0.8 : 0.62), h: H * (tall ? 0.36 : 0.5), data, colors: [acc, acc2], showValues: false, dur: Math.min(2.2, D * 0.6), t0: 0.5 });
      if (emoji && !tall) layers.push({ type: 'emoji', char: down ? '📉' : '📈', x: W * (tall ? 0.82 : 0.9), y: H * (tall ? 0.34 : 0.4), size: 130 * u, t0: 1.2, in: { fx: 'pop', dur: 0.5 }, loop: 'float' });
      return scene;
    }

    if (isOutro) {
      const head = keyPhrase(text, 7);
      layers.push({ type: 'emoji', char: emoji || '🔔', x: cx, y: H * (tall ? 0.3 : 0.28), size: 240 * u, in: { fx: 'drop', dur: 0.8 }, loop: { fx: 'wiggle', amp: 9, period: 1.1 } });
      const hs = fitT(head, mw, 2, 60 * u, 128 * u);
      layers.push(T(head, cx, H * (tall ? 0.52 : 0.58), hs, { split: 'word', t0: 0.4, in: { fx: 'pop', dur: 0.45 } }));
      layers.push({ type: 'rect', x: cx, y: H * (tall ? 0.52 : 0.58) + lineCount(head, hs, mw) * hs * 0.56 + 60 * u, w: 420 * u, h: 12 * u, r: 6 * u, fill: acc, t0: 1, in: { fx: 'wipe', dur: 0.5 } });
      layers.push({ type: 'particles', kind: 'stars', count: 60, colors: ['$ink', acc], seed: seed % 89 });
      return scene;
    }

    /* Mise en scène par défaut : typographie animée autour du mot fort. */
    const phrase = keyPhrase(text, 10);
    const kw = keyword(phrase);
    const idx = kw ? phrase.indexOf(kw) : -1;
    const variant = o.index === 0 ? 0 : 1 + (seed % 3);

    if (variant === 0) {
      /* carton d'ouverture */
      const size = fitT(phrase, mw, phrase.length > 26 ? 2 : 1, 80 * u, 170 * u);
      layers.push({ type: 'rect', x: cx, y: cy + lineCount(phrase, size, mw) * size * 0.56 + 56 * u, w: Math.min(mw, 520 * u), h: 14 * u, r: 7 * u, fill: acc, t0: 0.7, in: { fx: 'wipe', dur: 0.6 } });
      layers.push(T(phrase, cx, cy, size, { split: 'word', stagger: 0.09, t0: 0.15, in: { fx: 'pop', dur: 0.5 } }));
      if (emoji) layers.push({ type: 'emoji', char: emoji, x: tall ? cx : W * 0.86, y: tall ? H * 0.24 : H * 0.24, size: 170 * u, t0: 0.9, in: { fx: 'pop', dur: 0.5 }, loop: 'float' });
      layers.push({ type: 'particles', kind: 'dust', count: 40, colors: ['$ink'], seed: seed % 83 });
      return scene;
    }

    if (variant === 1 && idx >= 0 && kw.length >= 4) {
      /* trois lignes : avant / MOT FORT / après */
      const before = phrase.slice(0, idx).trim(), after = phrase.slice(idx + kw.length).replace(/^[\s,;:.!?…]+/, '').trim();
      const ks = fitT(kw, mw, 1, 110 * u, 250 * u);
      const ss = Math.round(clamp(ks * 0.42, 44 * u, 88 * u));
      let y = cy - (before ? ss * 0.9 : 0) + (after ? -ss * 0.2 : ss * 0.3);
      if (before) layers.push(T(before, cx, y - ks * 0.62, ss, { font: 'sans', weight: 600, in: { fx: 'slide-down', dur: 0.4 }, t0: 0.1 }));
      layers.push(T(kw, cx, y + (before ? ss * 0.45 : 0), ks, { color: '$bg', bg: acc, upper: true, t0: 0.4, in: { fx: 'pop', dur: 0.5 }, maxw: W }));
      if (after) layers.push(T(after, cx, y + ks * 0.78 + ss * 0.9, ss, { font: 'sans', weight: 600, in: { fx: 'slide-up', dur: 0.4 }, t0: 0.85, maxw: mw }));
      if (emoji) layers.push({ type: 'emoji', char: emoji, x: W * (tall ? 0.8 : 0.88), y: H * (tall ? 0.2 : 0.22), size: 150 * u, t0: 1, in: { fx: 'pop', dur: 0.5 }, loop: { fx: 'wiggle', amp: 6, period: 1.6 } });
      return scene;
    }

    if (variant === 2 || !emoji) {
      /* phrase alignée à gauche, barre d'accent, illustration à droite */
      const tw = tall ? W * 0.74 : W * (emoji ? 0.52 : 0.72);
      const size = fitT(phrase, tw, phrase.length > 30 ? 3 : 2, 62 * u, 138 * u);
      const left = W * (tall ? 0.1 : 0.11);
      layers.push({ type: 'rect', x: left, y: tall ? H * 0.58 : cy, w: 14 * u, h: Math.max(2, lineCount(phrase, size, tw)) * size * 1.1, r: 7 * u, fill: acc, ax: 0.5, in: { fx: 'zoom', dur: 0.4 } });
      layers.push(T(phrase, left + 54 * u, tall ? H * 0.58 : cy, size, { align: 'left', maxw: tw, split: 'word', t0: 0.2, in: { fx: 'slide-left', dur: 0.4 } }));
      if (emoji) {
        layers.push({ type: 'circle', x: tall ? cx : W * 0.78, y: tall ? H * 0.27 : cy, r: 230 * u, fill: acc2, opacity: 0.16, in: { fx: 'pop', dur: 0.6 }, t0: 0.5 });
        layers.push({ type: 'emoji', char: emoji, x: tall ? cx : W * 0.78, y: tall ? H * 0.27 : cy, size: 280 * u, t0: 0.6, in: { fx: 'pop', dur: 0.55 }, loop: 'float' });
      }
      return scene;
    }

    /* illustration centrée, phrase dessous */
    const size = fitT(phrase, mw, phrase.length > 30 ? 2 : 1, 62 * u, 132 * u);
    layers.push({ type: 'poly', x: cx, y: H * (tall ? 0.34 : 0.36), sides: 12, inner: 0.82, r: 250 * u, fill: acc, opacity: 0.2, in: { fx: 'spin', dur: 0.8 }, loop: { fx: 'spin', period: 24 } });
    layers.push({ type: 'emoji', char: emoji, x: cx, y: H * (tall ? 0.34 : 0.36), size: 300 * u, t0: 0.15, in: { fx: 'drop', dur: 0.8 }, loop: { fx: 'pulse', amp: 0.05, period: 2 } });
    layers.push(T(phrase, cx, H * (tall ? 0.62 : 0.74), size, { split: 'word', t0: 0.6, in: { fx: 'slide-up', dur: 0.45 } }));
    return scene;
  }

  B.Director = { splitScript, estimateDur, draft, keyPhrase, hash };
})(window.Bobine);
