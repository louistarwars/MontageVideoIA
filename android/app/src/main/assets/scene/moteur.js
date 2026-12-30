'use strict';
/* Moteur de scènes du Plateau. Chaque scène fournit render(ctx, t, B), fonction pure du temps. */
(() => {
const Regie = window.Regie; delete window.Regie;
const envoyer = o => Regie && Regie.message(JSON.stringify(o));
const vraiAttendre = window.setTimeout.bind(window);
const canal = new MessageChannel(); let file = [];
canal.port1.onmessage = () => { const f = file.shift(); f && f(); };
const souffler = () => new Promise(r => { file.push(r); canal.port2.postMessage(0); });

/* ---------- Déterminisme : ni hasard, ni horloge, ni réseau ---------- */
const alea = graine => { let a = (graine | 0) + 0x6D2B79F5; return () => { a |= 0; a = a + 0x6D2B79F5 | 0; let t = Math.imul(a ^ a >>> 15, 1 | a); t = t + Math.imul(t ^ t >>> 7, 61 | t) ^ t; return ((t ^ t >>> 14) >>> 0) / 4294967296; }; };
let hasard = alea(1); Math.random = () => hasard();
const horlogeVraie = performance.now.bind(performance);

const clamp = (v, a = 0, b = 1) => Math.min(b, Math.max(a, v));
const lerp = (a, b, k) => a + (b - a) * k;
const ease = {
  lineaire: x => x, entree: x => x * x * x, sortie: x => 1 - Math.pow(1 - x, 3),
  deux: x => x < .5 ? 4 * x * x * x : 1 - Math.pow(-2 * x + 2, 3) / 2,
  depasse: x => { const c = 1.70158; return 1 + (c + 1) * Math.pow(x - 1, 3) + c * Math.pow(x - 1, 2); },
  elastique: x => x === 0 || x === 1 ? x : Math.pow(2, -10 * x) * Math.sin((x * 10 - .75) * (2 * Math.PI) / 3) + 1,
  rebond: x => { const n = 7.5625, d = 2.75; if (x < 1 / d) return n * x * x; if (x < 2 / d) return n * (x -= 1.5 / d) * x + .75; if (x < 2.5 / d) return n * (x -= 2.25 / d) * x + .9375; return n * (x -= 2.625 / d) * x + .984375; },
};
const progres = (t, debut, fin, e) => (ease[e] || ease.deux)(clamp((t - debut) / Math.max(1e-6, fin - debut)));
const hachage = (x, y) => { const s = Math.sin(x * 127.1 + y * 311.7) * 43758.5453; return s - Math.floor(s); };
const bruit = (x, y = 0) => { const i = Math.floor(x), j = Math.floor(y), u = x - i, v = y - j, f = k => k * k * (3 - 2 * k);
  return lerp(lerp(hachage(i, j), hachage(i + 1, j), f(u)), lerp(hachage(i, j + 1), hachage(i + 1, j + 1), f(u)), f(v)); };

const police = (B, o) => `${o.graisse || 400} ${o.taille || 48}px "${o.police || B.police.texte}", sans-serif`;
function couper(ctx, texte, largeur) {
  const lignes = [];
  for (const par of String(texte).split('\n')) {
    let l = '';
    for (const mot of par.split(' ')) { const e = l ? l + ' ' + mot : mot; if (l && ctx.measureText(e).width > largeur) { lignes.push(l); l = mot; } else l = e; }
    lignes.push(l);
  }
  return lignes;
}
function texte(B, ctx, s, x, y, o = {}) {
  ctx.save();
  ctx.font = police(B, o); ctx.fillStyle = o.couleur || B.palette.texte; ctx.textAlign = o.alignement || 'left'; ctx.textBaseline = 'alphabetic';
  if (o.opacite != null) ctx.globalAlpha *= clamp(o.opacite);
  const taille = o.taille || 48, inter = taille * (o.interligne || 1.18);
  const lignes = o.largeur ? couper(ctx, s, o.largeur) : String(s).split('\n');
  let reste = o.apparition == null ? Infinity : Math.round(clamp(o.apparition) * lignes.join('').length);
  lignes.forEach((l, i) => {
    if (reste <= 0) return;
    let vu = l; if (reste < l.length) { vu = l.slice(0, reste);
      if (ctx.textAlign !== 'left') { const w = ctx.measureText(l).width; const x0 = ctx.textAlign === 'center' ? x - w / 2 : x - w; ctx.save(); ctx.textAlign = 'left'; ctx.fillText(vu, x0, y + i * inter); ctx.restore(); reste = 0; return; } }
    ctx.fillText(vu, x, y + i * inter); reste -= l.length;
  });
  const w = Math.max(...lignes.map(l => ctx.measureText(l).width));
  ctx.restore();
  return { largeur: w, hauteur: lignes.length * inter, lignes: lignes.length };
}
const arrondi = (ctx, x, y, w, h, r) => { ctx.beginPath(); ctx.roundRect(x, y, w, h, r); };
function tracer(ctx, pts, k) { // trait qui se dessine de 0 à 1
  k = clamp(k); if (pts.length < 2 || k === 0) return pts[0];
  const d = []; let total = 0;
  for (let i = 1; i < pts.length; i++) { const l = Math.hypot(pts[i][0] - pts[i - 1][0], pts[i][1] - pts[i - 1][1]); d.push(l); total += l; }
  let reste = total * k, fin = pts[0]; ctx.beginPath(); ctx.moveTo(...pts[0]);
  for (let i = 1; i < pts.length && reste > 0; i++) { const f = Math.min(1, reste / (d[i - 1] || 1)); fin = [lerp(pts[i - 1][0], pts[i][0], f), lerp(pts[i - 1][1], pts[i][1], f)]; ctx.lineTo(...fin); reste -= d[i - 1]; }
  ctx.stroke(); return fin;
}
async function formule(tex, o = {}) {
  await MathJax.startup.promise;
  const n = MathJax.tex2svg(tex, { display: o.bloc !== false }).querySelector('svg');
  const ex = (o.taille || 64) * .5, w = parseFloat(n.getAttribute('width')) * ex, h = parseFloat(n.getAttribute('height')) * ex, dens = 2;
  n.setAttribute('width', w * dens); n.setAttribute('height', h * dens); n.setAttribute('xmlns', 'http://www.w3.org/2000/svg'); n.style.color = o.couleur || '#000';
  if (n.querySelector('[data-mjx-error]')) throw new Error('formule invalide : ' + tex);
  const img = new Image(); img.src = 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(n.outerHTML.replace(/currentColor/g, o.couleur || '#000'));
  await img.decode();
  const c = document.createElement('canvas'); c.width = Math.ceil(w * dens); c.height = Math.ceil(h * dens); c.getContext('2d').drawImage(img, 0, 0);
  return { image: c, w, h, dessiner: (ctx, x, y, op = 1) => { ctx.save(); ctx.globalAlpha *= clamp(op); ctx.drawImage(c, x - w / 2, y - h / 2, w, h); ctx.restore(); } };
}
let trois3 = [];
function trois(w, h, o = {}) {
  const c = document.createElement('canvas'); c.width = w; c.height = h;
  const renderer = new THREE.WebGLRenderer({ canvas: c, alpha: true, antialias: true, preserveDrawingBuffer: true });
  renderer.setPixelRatio(1); renderer.setSize(w, h, false); trois3.push(renderer);
  const scene = new THREE.Scene(), camera = new THREE.PerspectiveCamera(o.angle || 45, w / h, .1, 1000); camera.position.z = 6;
  return { THREE, scene, camera, renderer, canvas: c, rendre() { renderer.render(scene, camera); return c; } };
}

/* ---------- Compilation ---------- */
const interdit = ['window', 'self', 'globalThis', 'top', 'parent', 'document', 'fetch', 'XMLHttpRequest', 'WebSocket', 'importScripts', 'localStorage', 'indexedDB', 'navigator', 'location', 'setTimeout', 'setInterval', 'requestAnimationFrame', 'Date', 'performance', 'MathJax'];
const toile = (w, h) => { const c = document.createElement('canvas'); c.width = w; c.height = h; return c; };
function compiler(code, noms) {
  return new Function(...interdit, 'THREE', 'creerToile', `"use strict";\n${code}\n;return {${noms.map(n => `${n}: typeof ${n} === 'function' ? ${n} : null`).join(',')}};`)
    (...interdit.map(() => undefined), window.THREE, toile);
}

let P = null; // projet chargé
let toileP, ctx;
let dessinAvatar = null, dessinLieu = null, objets = [], jeux = {};
const sansControle = f => { const g = surveille; surveille = null; try { return f(); } finally { surveille = g; } };
const signe = s => { let h = 7; for (const c of String(s)) h = h * 31 + c.charCodeAt(0) | 0; return Math.abs(h); };
/** Bouche d'après la vraie voix : quinze mesures par seconde, de 0 à 9. */
function bouche(B, t, qui) {
  const f = B.phrases.find(f => t >= f.debut && t < f.fin && (f.qui || '') === (qui || '')); if (!f) return 0;
  if (!f.bouche) return .35 + .35 * Math.sin(t * 21) * Math.sin(t * 13.7);
  const x = (t - f.debut) * 15, i = Math.floor(x), v = k => (+f.bouche[Math.min(k, f.bouche.length - 1)] || 0) / 9; return lerp(v(i), v(i + 1), x - i);
}
function jeuDe(B, t, qui, j = {}) {
  const g = signe(qui || 'elle') % 97, c = (t + g * .37) % 3.7, k = Math.floor((t + g) / 1.9);
  return { bouche: bouche(B, t, qui), cligne: c < .16 ? 1 - Math.abs(c - .08) / .08 : 0, regard: { x: (hachage(k, g) - .5) * .7, y: (hachage(g, k) - .5) * .4 }, tremble: 0, ...j };
}
function outils(W, H, s) {
  const vertical = H > W;
  const B = { W, H, vertical, duree: s.duree || 4, phrases: s.phrases || [], palette: P.palette, police: P.police, titre: s.titre || '',
    zone: P.sousTitres ? (vertical ? { x: 80, y: 180, w: W - 200, h: H * .70 - 180 } : { x: 110, y: 80, w: W - 220, h: H * .82 - 80 }) : { x: W * .05, y: H * .05, w: W * .9, h: H * .9 },
    clamp, lerp, ease, p: progres, alea, bruit, arrondi, tracer, formule, trois, toile, THREE: window.THREE,
    map: (v, a, b, c, d) => lerp(c, d, clamp((v - a) / (b - a))),
    texte: (c, t, x, y, o) => texte(B, c, t, x, y, o),
    phrase: t => { let k = -1; B.phrases.forEach((f, i) => { if (t >= f.debut) k = i; }); return k; },
    avatar: (c, x, y, taille, t = 0, humeur, jeu) => {
      if (!dessinAvatar) return; const f = B.phrases.find(f => !f.qui && t >= f.debut - .15 && t < f.fin + .5), j = jeuDe(B, t, '', jeu);
      // Un visage sous les sous-titres : le contrôle le signale.
      if (surveille && c === ctx && P.sousTitres) { const T = c.getTransform(), Y = T.b * x + T.d * y + T.f, r = taille * Math.hypot(T.b, T.d) * .12, b = H > W ? [.75, .82] : [.86, .97]; if (Y + r > H * b[0] && Y - r < H * b[1]) masque = true; }
      c.save(); c.translate(x - taille / 2 + j.tremble * Math.sin(t * 71) * taille * .015, y - taille / 2); c.scale(taille / 1000, taille / 1000);
      try { dessinAvatar(c, t, humeur || (f && f.humeur) || 'neutre', B, j); } finally { c.restore(); } },
    copie: (c, nom, x, y, taille, t = 0, humeur, jeu) => {
      const n = Math.max(8, Math.round(taille)), cle = 'c' + n, o = B[cle] || (B[cle] = toile(n, n)), g = o.getContext('2d'); g.setTransform(1, 0, 0, 1, 0, 0); g.globalAlpha = 1; g.globalCompositeOperation = 'source-over'; g.clearRect(0, 0, n, n);
      const f = B.phrases.find(f => f.qui === nom && t >= f.debut - .15 && t < f.fin + .5);
      if (dessinAvatar) { g.save(); g.scale(n / 1000, n / 1000); try { dessinAvatar(g, t + signe(nom) % 50 / 10, humeur || (f && f.humeur) || 'neutre', B, jeuDe(B, t, nom, jeu)); } finally { g.restore(); } }
      g.globalCompositeOperation = 'source-atop'; g.globalAlpha = .42; g.fillStyle = `hsl(${signe(nom) % 360} 70% 50%)`; g.fillRect(0, 0, n, n);
      c.drawImage(o, x - taille / 2, y - taille / 2, taille, taille); sansControle(() => { const e = Math.max(34, taille * .12), Y = y + taille * .5 + e * 1.1; c.save(); c.font = police(B, { taille: e, graisse: 700 }); const w = c.measureText(nom).width; c.fillStyle = B.palette.surface; arrondi(c, x - w / 2 - e * .4, Y - e, w + e * .8, e * 1.35, e * .3); c.fill(); c.restore(); texte(B, c, nom, x, Y, { taille: e, graisse: 700, alignement: 'center' }); }); },
    lieu: (c, t = 0) => sansControle(() => {
      const e = Math.max(W / 1920, H / 1080); c.save(); c.translate(W / 2 - 960 * e, H / 2 - 540 * e); c.scale(e, e); const L = Object.create(B); L.W = 1920; L.H = 1080;
      try {
        if (dessinLieu) { c.save(); dessinLieu(c, t, L); c.restore(); } else { c.fillStyle = B.palette.doux; c.fillRect(0, 0, 1920, 1080); c.fillStyle = B.palette.surface; c.fillRect(0, 780, 1920, 300); }
        for (const o of objets) { const k = o.taille * 1080; c.save(); c.translate(o.x * 1920 - k / 2, o.y * 1080 - k / 2); c.scale(k / 1000, k / 1000); try { o.f(c, t, L); } catch (x) { throw new Error(`objet « ${o.nom} » : ${x.message}`); } finally { c.restore(); } }
      } finally { c.restore(); } }),
    plan: (c, p, f) => { const z = p.zoom || 1; c.save(); c.translate(W / 2, H / 2); c.scale(z, z); c.translate(-(p.x == null ? W / 2 : p.x), -(p.y == null ? H / 2 : p.y)); try { f(); } finally { c.restore(); } },
    plans: (c, t, l, f) => { let p = l[0] || {}; for (const q of l) if (t >= (q.de || 0)) p = q; B.plan(c, p, () => f(p)); },
    choc: (t, quand = 0, force = .16) => t < quand ? 1 : 1 + force * Math.exp(-(t - quand) * 7),
    tremble: (c, t, force, f) => { c.save(); c.translate((bruit(t * 19, 3) - .5) * 2 * force, (bruit(7, t * 23) - .5) * 2 * force); try { f(); } finally { c.restore(); } },
    bulle: (c, s, x, y, o = {}) => {
      const taille = o.taille || 46, larg = o.largeur || W * .4; c.save(); c.font = police(B, { ...o, taille, graisse: 700 }); const l = couper(c, s, larg), w = Math.max(...l.map(k => c.measureText(k).width)) + taille * 1.2, h = l.length * taille * 1.18 + taille * .8;
      const X = clamp(x - w / 2, 12, W - w - 12), Y = y - h - taille * .7; c.fillStyle = o.fond || B.palette.surface; arrondi(c, X, Y, w, h, taille * .5); c.fill(); c.beginPath(); c.moveTo(clamp(x - taille * .4, X + 8, X + w - 40), Y + h - 1); c.lineTo(x, y); c.lineTo(clamp(x + taille * .4, X + 40, X + w - 8), Y + h - 1); c.fill(); c.restore();
      texte(B, c, l.join('\n'), X + taille * .6, Y + taille * 1.25, { taille, graisse: 700, couleur: o.couleur, police: o.police }); },
    coups: id => (jeux[id] ? jeux[id].etats.length : 0),
    jeu: (c, id, n, x, y, taille, t = 0) => { const j = jeux[id]; if (!j) throw new Error('jeu inconnu : ' + id); const e = j.etats[clamp(Math.floor(n), 0, j.etats.length - 1)]; c.save(); c.translate(x - taille / 2, y - taille / 2); c.scale(taille / 1000, taille / 1000); try { j.dessiner(c, t, JSON.parse(JSON.stringify(e)), B); } finally { c.restore(); } } };
  return B;
}
// Bibliothèques lourdes : seulement si une scène s'en sert.
const biblio = src => new Promise((ok, non) => { const s = document.createElement('script'); s.src = src; s.onload = ok; s.onerror = () => non(new Error('bibliothèque absente : ' + src)); document.head.append(s); });
async function charger(o) {
  const tout = JSON.stringify(o);
  if (!window.THREE && /THREE|trois/.test(tout)) await biblio('lib/three.js');
  if (!(window.MathJax && window.MathJax.tex2svg) && /formule/.test(tout)) { await biblio('lib/mathjax.js'); await window.MathJax.startup.promise; }
  trois3.forEach(r => { r.dispose(); r.forceContextLoss(); }); trois3 = [];
  P = o; dessinAvatar = o.avatar ? compiler(o.avatar, ['dessiner']).dessiner : null;
  try { dessinLieu = o.lieu ? compiler(o.lieu, ['lieu']).lieu : null; } catch (e) { throw new Error('lieu : ' + e.message); }
  if (o.lieu && !dessinLieu) throw new Error('la fonction lieu(ctx, t, B) est absente');
  objets = (o.objets || []).map(x => { let f; try { f = compiler(x.code, ['objet']).objet; } catch (e) { throw new Error(`objet « ${x.nom} » : ${e.message}`); } if (!f) throw new Error(`objet « ${x.nom} » : la fonction objet(ctx, t, B) est absente`); return { ...x, f }; });
  jeux = {}; for (const id in o.jeux || {}) jeux[id] = { etats: o.jeux[id].etats, dessiner: compiler(o.jeux[id].code, ['dessiner']).dessiner };
  document.body.style.zoom = 1;
  if (toileP) toileP.remove();
  toileP = toile(o.W, o.H); document.body.appendChild(toileP); ctx = toileP.getContext('2d', { alpha: false });
  const polices = new Set([o.police.titre, o.police.texte, 'Atkinson Hyperlegible', ...['Bricolage Grotesque', 'Atkinson Hyperlegible', 'Inter', 'Space Grotesk', 'Fraunces', 'JetBrains Mono', 'Caveat', 'Bebas Neue', 'Archivo Black', 'DM Serif Display'].filter(p => tout.includes(p))]);
  await Promise.all([...polices].flatMap(p => [400, 700, 800].map(g => document.fonts.load(`${g} 40px "${p}"`, 'Aéœ').catch(() => 0))));
  for (const s of o.scenes) {
    hasard = alea(s.numero * 7919 + 1);
    try {
      const m = compiler(s.code, ['preparer', 'render']);
      if (!m.render) throw new Error('la fonction render(ctx, t, B) est absente');
      s.B = outils(o.W, o.H, s); if (m.preparer) await m.preparer(s.B); s.render = m.render;
    } catch (e) { throw new Error(`scène ${s.numero} : ${e.message}${ligne(e)}`); }
  }
  return {};
}
const ligne = e => { const m = /<anonymous>:(\d+):(\d+)/.exec(e.stack || ''); return m ? ` (ligne ${m[1] - 3})` : ''; };

function sousTitre(s, t) {
  const f = s.phrases.find(f => t >= f.debut && t < f.fin + .12); if (!f) return;
  const { W, H } = P, v = H > W, taille = v ? 62 : 50, larg = v ? W * .82 : W * .74;
  ctx.save(); ctx.font = `700 ${taille}px "Atkinson Hyperlegible", sans-serif`; ctx.textAlign = 'center'; ctx.textBaseline = 'alphabetic';
  const par = 2, lignes = couper(ctx, f.texte, larg), blocs = []; for (let i = 0; i < lignes.length; i += par) blocs.push(lignes.slice(i, i + par));
  // Évite le mot orphelin : on rééquilibre chaque bloc de deux lignes.
  blocs.forEach((b, i) => { if (b.length < 2) return; const l = b.join(' '); for (let w = ctx.measureText(l).width * .52; w < larg; w += 24) { const c = couper(ctx, l, w); if (c.length === 2) { blocs[i] = c; break; } } });
  const poids = blocs.map(b => b.join(' ').length), tot = poids.reduce((a, b) => a + b, 0); let k = 0, c = 0; const av = (t - f.debut) / Math.max(.01, f.fin - f.debut) * tot;
  while (k < blocs.length - 1 && av >= c + poids[k]) { c += poids[k]; k++; }
  if (f.qui) { const e = taille * .62, y = (v ? H * .80 : H * .945) - (Math.max(1, blocs[k].length) - 1) * taille * 1.25 - taille * 1.12; ctx.save(); ctx.font = `800 ${e}px "Atkinson Hyperlegible", sans-serif`; const w = ctx.measureText(f.qui).width; ctx.fillStyle = `hsl(${signe(f.qui) % 360} 75% 78%)`; arrondi(ctx, W / 2 - w / 2 - 16, y - e, w + 32, e * 1.3, 10); ctx.fill(); ctx.fillStyle = '#14101f'; ctx.fillText(f.qui, W / 2, y - e * .05); ctx.restore(); }
  const b = blocs[k], inter = taille * 1.25, bas = v ? H * .80 : H * .945;
  b.forEach((l, i) => { const y = bas - (b.length - 1 - i) * inter, w = ctx.measureText(l).width; ctx.fillStyle = 'rgba(12,10,20,.82)'; arrondi(ctx, W / 2 - w / 2 - 22, y - taille * .92, w + 44, inter + 1, 12); ctx.fill(); });
  ctx.fillStyle = '#fff'; b.forEach((l, i) => ctx.fillText(l, W / 2, bas - (b.length - 1 - i) * inter));
  ctx.restore();
}
function dessiner(s, t) {
  hasard = alea(s.numero * 7919 + Math.round(t * 1000));
  ctx.reset ? ctx.reset() : ctx.setTransform(1, 0, 0, 1, 0, 0);
  ctx.fillStyle = P.palette.fond; ctx.fillRect(0, 0, P.W, P.H);
  ctx.save(); try { s.render(ctx, t, s.B); } catch (e) { throw new Error(`scène ${s.numero} à t=${t.toFixed(2)} : ${e.message}${ligne(e)}`); }
  let n = 0; while (n++ < 60) ctx.restore();
  ctx.setTransform(1, 0, 0, 1, 0, 0); ctx.globalAlpha = 1; ctx.globalCompositeOperation = 'source-over'; ctx.filter = 'none'; ctx.shadowColor = 'transparent';
  if (P.sousTitres) { surveille = null; sousTitre(s, t); }
  if (s.miseEnScene) { surveille = null; const e = Math.min(P.W, P.H) * .03; ctx.save(); ctx.font = `700 ${e}px "Atkinson Hyperlegible", sans-serif`; const w = ctx.measureText('mise en scène').width, y = P.H > P.W ? 120 : 28; ctx.fillStyle = 'rgba(12,10,20,.82)'; arrondi(ctx, 28, y, w + e * 1.2, e * 1.7, 8); ctx.fill(); ctx.fillStyle = '#fff'; ctx.fillText('mise en scène', 28 + e * .6, y + e * 1.2); ctx.restore(); }
}

/* ---------- Contrôle automatique des textes ---------- */
let surveille = null, masque = false;
for (const nom of ['fillText', 'strokeText']) {
  const vrai = CanvasRenderingContext2D.prototype[nom];
  CanvasRenderingContext2D.prototype[nom] = function (s, x, y, max) {
    if (surveille && this === ctx && String(s).trim() && this.globalAlpha > .35) {
      const m = this.measureText(s), T = this.getTransform();
      const cs = [[-m.actualBoundingBoxLeft, -m.actualBoundingBoxAscent], [m.actualBoundingBoxRight, -m.actualBoundingBoxAscent], [m.actualBoundingBoxRight, m.actualBoundingBoxDescent], [-m.actualBoundingBoxLeft, m.actualBoundingBoxDescent]]
        .map(([a, b]) => [T.a * (x + a) + T.c * (y + b) + T.e, T.b * (x + a) + T.d * (y + b) + T.f]);
      const xs = cs.map(c => c[0]), ys = cs.map(c => c[1]), taille = parseFloat(/(\d+(\.\d+)?)px/.exec(this.font)?.[1] || 0) * Math.hypot(T.b, T.d);
      surveille.push({ s: String(s).slice(0, 40), x0: Math.min(...xs), x1: Math.max(...xs), y0: Math.min(...ys), y1: Math.max(...ys), taille });
    }
    return max === undefined ? vrai.call(this, s, x, y) : vrai.call(this, s, x, y, max);
  };
}
const mini = toile(48, 27), cm = mini.getContext('2d', { willReadFrequently: true });
function empreinte() { cm.drawImage(toileP, 0, 0, 48, 27); return cm.getImageData(0, 0, 48, 27).data; }
function controler(s, t) {
  const W = P.W, H = P.H, pb = [], boites = surveille = []; masque = false; dessiner(s, t); surveille = null;
  const min = Math.min(W, H) * .026, d = `scène ${s.numero} à ${t.toFixed(1)} s`;
  if (masque) pb.push(`${d} : ton visage est caché par les sous-titres`);
  for (const b of boites) {
    if (b.x0 < 4 || b.x1 > W - 4 || b.y0 < 2 || b.y1 > H - 2) pb.push(`${d} : texte coupé par le bord « ${b.s} »`);
    else if (P.sousTitres && b.y1 > H * (H > W ? .73 : .86) && b.y0 < H * (H > W ? .83 : 1)) pb.push(`${d} : « ${b.s} » est dans la zone des sous-titres`);
    if (b.taille && b.taille < min) pb.push(`${d} : « ${b.s} » trop petit pour un mobile (${Math.round(b.taille)} px, minimum ${Math.ceil(min)})`);
  }
  for (let i = 0; i < boites.length; i++) for (let j = i + 1; j < boites.length; j++) {
    const a = boites[i], b = boites[j]; if (a.s === b.s) continue;
    const ix = Math.min(a.x1, b.x1) - Math.max(a.x0, b.x0), iy = Math.min(a.y1, b.y1) - Math.max(a.y0, b.y0);
    if (ix > 0 && iy > 0 && ix * iy > .22 * Math.min((a.x1 - a.x0) * (a.y1 - a.y0), (b.x1 - b.x0) * (b.y1 - b.y0))) pb.push(`${d} : « ${a.s} » chevauche « ${b.s} »`);
  }
  const e = empreinte(); let mn = 255, mx = 0; for (let i = 0; i < 48 * 20 * 4; i += 4) { const l = .3 * e[i] + .59 * e[i + 1] + .11 * e[i + 2]; mn = Math.min(mn, l); mx = Math.max(mx, l); }
  if (mx - mn < 14 && t > .6) pb.push(`${d} : écran presque vide`);
  return { pb: [...new Set(pb)].slice(0, 8), e: Uint8ClampedArray.from(e) };
}
const base64 = o => new Promise((ok, ko) => { const r = new FileReader(); r.onload = () => ok(r.result.slice(r.result.indexOf(',') + 1)); r.onerror = ko; r.readAsDataURL(o); });

/* ---------- Commandes appelées par l'app ---------- */
const copier = o => JSON.parse(JSON.stringify(o));
const commandes = {
  charger,
  /** Petits jeux du tournage : mêmes murs que les scènes. actions : essai, voir, jouer. */
  async jeu({ code, action, etat, coup, graine = 1 }) {
    const j = compiler(code, ['nouveau', 'coups', 'jouer', 'fin', 'decrire', 'dessiner']); for (const n of ['nouveau', 'coups', 'jouer', 'fin', 'dessiner']) if (!j[n]) throw new Error(`la fonction ${n} est absente`);
    const propre = e => { if (!e || typeof e !== 'object' || Array.isArray(e)) throw new Error("l'état doit être un objet simple"); const s = JSON.stringify(e); if (s.length > 3500) throw new Error("l'état du jeu est trop gros (3500 caractères au plus)"); return JSON.parse(s); };
    const permis = e => { const c = j.coups(copier(e)); if (!Array.isArray(c)) throw new Error('coups(etat) doit rendre une liste'); return [...new Set(c.map(String))]; };
    const fini = e => { const f = j.fin(copier(e)); return f == null || f === false ? null : String(f); };
    let bilan = '';
    if (action === 'essai') {
      const fins = [];
      for (let g = 0; g < 4; g++) { const h = alea(graine + g * 101); let e = propre(j.nouveau(h)), n = 0, f = null; while (n < 150 && (f = fini(e)) == null) { const c = permis(e); if (!c.length) throw new Error(`plus aucun coup possible après ${n} coups, et la partie n'est pas finie`); e = propre(j.jouer(copier(e), c[Math.floor(h() * c.length)], h)); n++; if (n % 10 === 0) await souffler(); } fins.push(f == null ? `pas finie en ${n} coups` : `${n} coups, ${f}`); }
      bilan = fins.join(' ; '); etat = j.nouveau(alea(graine));
    } else if (action === 'jouer') { if (!permis(etat).includes(coup)) throw new Error('coup interdit'); etat = j.jouer(copier(etat), coup, alea(graine)); }
    etat = propre(etat); const f = fini(etat), r = { etat, coups: f == null ? permis(etat) : [], texte: j.decrire ? String(j.decrire(copier(etat))) : JSON.stringify(etat), bilan }; if (f != null) r.fin = f;
    if (action === 'essai') { const c = toile(1000, 1000), x = c.getContext('2d'); x.fillStyle = P.palette.fond; x.fillRect(0, 0, 1000, 1000); j.dessiner(x, 1, copier(etat), outils(1000, 1000, {})); const m = toile(480, 480); m.getContext('2d').drawImage(c, 0, 0, 480, 480); r.image = m.toDataURL('image/jpeg', .85).split(',')[1]; }
    return r;
  },
  /** Planches d'images : instants = [[numéroScène, t], …]. */
  async images({ instants, colonnes = 3, tuile = 480, parPlanche = 12 }) {
    const problemes = [], h = Math.round(tuile * P.H / P.W), planches = []; const vues = {};
    for (let d = 0; d < instants.length; d += parPlanche) {
      const lot = instants.slice(d, d + parPlanche), col = Math.min(colonnes, lot.length), c = toile(col * tuile, Math.ceil(lot.length / col) * (h + 30)), x = c.getContext('2d');
      x.fillStyle = '#111'; x.fillRect(0, 0, c.width, c.height);
      for (let i = 0; i < lot.length; i++) {
        const [n, t] = lot[i], s = P.scenes.find(s => s.numero === n); if (!s) throw new Error('scène inconnue : ' + n);
        const r = controler(s, t); problemes.push(...r.pb); (vues[n] = vues[n] || []).push(r.e);
        const X = (i % col) * tuile, Y = Math.floor(i / col) * (h + 30); x.drawImage(toileP, X, Y + 30, tuile, h);
        x.fillStyle = '#fff'; x.font = '700 20px sans-serif'; x.fillText(`scène ${n} · ${t.toFixed(1)} s`, X + 8, Y + 22); await souffler();
      }
      planches.push(c.toDataURL('image/jpeg', .82).split(',')[1]);
    }
    for (const n in vues) if (vues[n].length > 1 && vues[n].slice(1).every(v => { let k = 0; for (let i = 0; i < v.length; i++) k += Math.abs(v[i] - vues[n][0][i]); return k / v.length < .6; })) problemes.push(`scène ${n} : rien ne bouge d'une image à l'autre`);
    return { planches, problemes };
  },
  /** Image fixe pleine taille (miniature, avatar, bannière). */
  async fixe({ t = 1, png = false, scene = 1, transparent = false }) {
    const s = P.scenes.find(s => s.numero === scene) || P.scenes[0]; const r = controler(s, t); dessiner(s, t);
    if (transparent) { const c = toile(P.W, P.H); s.render(c.getContext('2d'), t, s.B); const b = await new Promise(ok => c.toBlob(ok, 'image/png')); return { image: await base64(b), petit: '', problemes: r.pb }; }
    const b = await new Promise(ok => toileP.toBlob(ok, png ? 'image/png' : 'image/jpeg', .92)); const petit = toile(168, Math.round(168 * P.H / P.W)); petit.getContext('2d').drawImage(toileP, 0, 0, petit.width, petit.height);
    return { image: await base64(b), petit: petit.toDataURL('image/jpeg', .9).split(',')[1], problemes: r.pb };
  },
  async capacites() {
    if (typeof VideoEncoder === 'undefined') return { webcodecs: false };
    const c = await VideoEncoder.isConfigSupported(config(1920, 1080, 30, 9e6)).catch(() => ({ supported: false })); return { webcodecs: !!c.supported, ua: navigator.userAgent.replace(/.*(Chrome\/\d+).*/, '$1') };
  },
  /** Moteur A : WebCodecs, image par image. */
  async encoder({ scene, ips, debit }) {
    const s = P.scenes.find(s => s.numero === scene), n = Math.round(s.duree * ips); let faute = null, recu = 0, chaine = Promise.resolve();
    const enc = new VideoEncoder({ error: e => { faute = e; }, output: c => { const b = new Uint8Array(c.byteLength); c.copyTo(b); const cle = c.type === 'key', ts = c.timestamp; recu++;
      chaine = chaine.then(async () => Regie.trame(await base64(new Blob([b])), cle, ts)); } });
    enc.configure(config(P.W, P.H, ips, debit)); toileP.style.display = 'none'; const t0 = horlogeVraie();
    for (let i = 0; i < n; i++) {
      if (faute) throw faute;
      dessiner(s, i / ips); const f = new VideoFrame(toileP, { timestamp: Math.round(i * 1e6 / ips), duration: Math.round(1e6 / ips) }); enc.encode(f, { keyFrame: i % (ips * 2) === 0 }); f.close();
      let g = 0; while (enc.encodeQueueSize > 3 && !faute) { if (++g > 50) await new Promise(r => vraiAttendre(r, 2)); else await souffler(); }
      if (i % 15 === 0) { await chaine; envoyer({ avance: i / n }); }
    }
    await enc.flush(); if (faute) throw faute; enc.close(); await chaine;
    return { images: n, recues: recu, ms: Math.round(horlogeVraie() - t0) };
  },
  /** Moteur B : la page dessine, l'app capture l'écran virtuel. Un témoin binaire identifie l'image. */
  async image({ scene, i, ips }) {
    toileP.style.display = 'block';
    const s = P.scenes.find(s => s.numero === scene); dessiner(s, i / ips);
    if (!P.temoin) { P.temoin = toile(16 * 16, 16); P.temoin.style.cssText = 'position:absolute;left:0;top:' + P.H + 'px'; document.body.appendChild(P.temoin); }
    const x = P.temoin.getContext('2d'), v = (i + 1) | (scene << 13 & 0xE000); x.fillStyle = '#000'; x.fillRect(0, 0, 256, 16); x.fillStyle = '#fff';
    for (let b = 0; b < 16; b++) if (v >> b & 1) x.fillRect(b * 16, 0, 16, 16);
    return { v };
  },
};
function config(w, h, ips, debit) { return { codec: 'avc1.640028', width: w, height: h, framerate: ips, bitrate: debit, latencyMode: 'quality', hardwareAcceleration: 'no-preference', avc: { format: 'annexb' } }; }
window.Moteur = { executer(id, nom, args) { Promise.resolve().then(() => commandes[nom](args)).then(r => envoyer({ id, ok: true, r }), e => envoyer({ id, ok: false, erreur: String(e && e.message || e).slice(0, 600) })); } };
if (Regie) envoyer({ pret: true });
})();
