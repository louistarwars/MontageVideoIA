function render(ctx, t, B) {
  const { W, H, palette: P } = B; const g = ctx.createLinearGradient(0, 0, W, H); g.addColorStop(0, '#1B1140'); g.addColorStop(1, P.accent2); ctx.fillStyle = g; ctx.fillRect(0, 0, W, H);
  ctx.fillStyle = '#FFF3D6'; ctx.beginPath(); ctx.arc(W * .82, H * .24, H * .17, 0, 7); ctx.fill(); ctx.fillStyle = 'rgba(28,20,51,.12)'; for (const [x, y, r] of [[.79, .2, .03], [.85, .28, .045], [.83, .15, .02]]) { ctx.beginPath(); ctx.arc(W * x, H * y, H * r, 0, 7); ctx.fill(); }
  for (let i = 0; i < 42; i++) { ctx.fillStyle = i % 2 ? '#FFE0D0' : '#fff'; ctx.fillRect(W * .735 + Math.sin(i) * 5, H * .97 - i * 12.4, W * .17, 13); }
  B.texte(ctx, '42 PLIS', W * .055, H * .42, { taille: 250, graisse: 800, police: B.police.titre, couleur: '#fff' });
  B.texte(ctx, 'et tu touches\nla Lune', W * .06, H * .64, { taille: 130, graisse: 800, police: B.police.titre, couleur: P.accent });
}
