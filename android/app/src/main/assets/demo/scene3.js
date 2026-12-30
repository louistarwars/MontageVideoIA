const reperes = [[22, 'Tour Eiffel', '330 m'], [27, 'Everest', '8 849 m'], [30, 'Bord de l’espace', '100 km'], [36, 'Paris – New York', '5 800 km'], [42, 'La Lune', '384 400 km']];
let etoiles; function preparer(B) { const r = B.alea(5); etoiles = Array.from({ length: 160 }, () => [r() * B.W, r() * B.H * 3, 1 + r() * 2.5]); }
function render(ctx, t, B) {
  const { W, H, palette: P } = B, n = B.lerp(20, 42.4, B.p(t, .3, B.duree - 1.2, 'deux')), u = (n - 20) / 22;
  const m = (a, b) => Math.round(B.lerp(a, b, u)); const g = ctx.createLinearGradient(0, 0, 0, H); g.addColorStop(0, `rgb(${m(120, 12)},${m(170, 8)},${m(255, 36)})`); g.addColorStop(1, `rgb(${m(220, 40)},${m(230, 26)},${m(255, 110)})`); ctx.fillStyle = g; ctx.fillRect(0, 0, W, H);
  ctx.fillStyle = '#fff'; ctx.globalAlpha = u; for (const [x, y, r] of etoiles) { const Y = (y + u * 900) % (H * 1.2); ctx.beginPath(); ctx.arc(x, Y, r, 0, 7); ctx.fill(); } ctx.globalAlpha = 1;
  const y = v => H * .42 - (v - n) * 150, x0 = W * .62;
  ctx.fillStyle = '#fff'; ctx.fillRect(x0, y(n), 190, H); ctx.fillStyle = 'rgba(61,43,184,.18)'; for (let v = 0; v < 60; v++) ctx.fillRect(x0, y(n) + v * 22, 190, 4); ctx.fillStyle = P.accent; ctx.fillRect(x0 - 10, y(n) - 12, 210, 12);
  for (const [v, nom, d] of reperes) { const Y = y(v); if (Y < -80 || Y > H * .8) continue; ctx.strokeStyle = 'rgba(255,255,255,.7)'; ctx.lineWidth = 4; ctx.beginPath(); ctx.moveTo(x0 + 230, Y); ctx.lineTo(x0 + 300, Y); ctx.stroke(); if (v === 42) { ctx.fillStyle = '#FFF3D6'; ctx.beginPath(); ctx.arc(x0 + 95, Y - 130, 105, 0, 7); ctx.fill(); }
    B.texte(ctx, nom, x0 + 320, Y + 4, { taille: 46, graisse: 700, couleur: u > .25 ? '#fff' : P.texte }); B.texte(ctx, d, x0 + 320, Y + 56, { taille: 38, couleur: u > .25 ? '#fff' : P.texte }); }
  const c = u > .25 ? '#fff' : P.texte; B.texte(ctx, 'pli', 130, H * .28, { taille: 80, graisse: 700, couleur: c }); B.texte(ctx, String(Math.floor(n)), 120, H * .58, { taille: 330, graisse: 800, police: B.police.titre, couleur: u > .25 ? '#fff' : P.accent2 });
}
