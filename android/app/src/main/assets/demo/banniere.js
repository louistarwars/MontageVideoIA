function render(ctx, t, B) {
  const { W, H, palette: P } = B; ctx.fillStyle = P.accent2; ctx.fillRect(0, 0, W, H);
  const r = B.alea(3); for (let i = 0; i < 46; i++) { const x = r() * W, y = r() * H, s = 60 + r() * 220; if (y > H / 2 - 210 - s && y < H / 2 + 210 + s * .3) continue; ctx.save(); ctx.translate(x, y); ctx.rotate(r() * 6); ctx.fillStyle = i % 3 ? 'rgba(255,255,255,.07)' : P.accent; ctx.beginPath(); ctx.moveTo(0, 0); ctx.lineTo(s, s * .2); ctx.lineTo(s * .3, s * .8); ctx.fill(); ctx.restore(); }
  B.avatar(ctx, W / 2 - 560, H / 2, 330, 1); B.texte(ctx, B.titre, W / 2 - 360, H / 2 + 60, { taille: 190, graisse: 800, police: B.police.titre, couleur: '#fff' });
}
