// Prototype de 10 s : une feuille qui se plie, une pile qui grandit.
let pts;
function preparer(B) { const r = B.alea(7); pts = Array.from({ length: 70 }, () => [r() * B.W, r() * B.H, 1 + r() * 3, r() * 6]); }
function render(ctx, t, B) {
  const { W, H, palette: P } = B, cx = W * .7, sol = H * .78;
  const g = ctx.createLinearGradient(0, 0, 0, H); g.addColorStop(0, '#1B1140'); g.addColorStop(1, '#3D2BB8'); ctx.fillStyle = g; ctx.fillRect(0, 0, W, H);
  for (const [x, y, r, d] of pts) { ctx.globalAlpha = .35 + .35 * Math.sin(t * 2 + d); ctx.fillStyle = '#fff'; ctx.beginPath(); ctx.arc(x, y * .8, r, 0, 7); ctx.fill(); }
  ctx.globalAlpha = 1;
  const n = Math.min(9, Math.floor(Math.max(0, t - 1) / .85)), k = B.p(t, 1 + n * .85, 1.6 + n * .85, 'depasse');
  const niveaux = Math.pow(2, n) * (t < 1 ? 1 : 1), h = Math.min(H * .62, 3 + niveaux * 1.18), larg = Math.max(90, 620 * Math.pow(.82, n));
  ctx.save(); ctx.translate(cx, sol); ctx.scale(1 + .10 * (1 - k), .82 + .18 * k);
  const c = Math.min(60, Math.max(1, Math.round(h / 5)));
  for (let i = 0; i < c; i++) { ctx.fillStyle = i % 2 ? '#FFE9DC' : '#fff'; ctx.fillRect(-larg / 2 + Math.sin(i * 1.7) * 3, -(i + 1) * h / c, larg, h / c + .6); }
  ctx.fillStyle = P.accent; ctx.fillRect(-larg / 2 - 6, -h - 8, larg + 12, 8); ctx.restore();
  ctx.fillStyle = 'rgba(255,255,255,.18)'; ctx.fillRect(cx - 420, sol, 840, 4);
  const e = B.p(t, .1, .9, 'depasse');
  B.texte(ctx, 'Une feuille.', 130, 250, { taille: 110, graisse: 800, police: B.police.titre, couleur: '#fff', apparition: B.p(t, .1, .9, 'lineaire') });
  ctx.save(); ctx.translate(130, 560); ctx.scale(e, e);
  B.texte(ctx, String(n), 0, 0, { taille: 260, graisse: 800, police: B.police.titre, couleur: P.accent });
  B.texte(ctx, n > 1 ? 'plis' : 'pli', n > 9 ? 340 : 190, 0, { taille: 90, graisse: 700, police: B.police.titre, couleur: '#fff' }); ctx.restore();
  B.texte(ctx, Math.pow(2, n).toLocaleString('fr-FR') + (n ? ' épaisseurs' : ' épaisseur'), 130, 670, { taille: 58, graisse: 700, couleur: '#D9D2F0', opacite: B.p(t, .8, 1.3) });
}
