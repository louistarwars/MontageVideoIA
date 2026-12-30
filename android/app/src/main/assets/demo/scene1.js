function render(ctx, t, B) {
  const { W, H, palette: P } = B; ctx.fillStyle = P.accent2; ctx.fillRect(0, 0, W, H);
  const d = B.phrases[1] ? B.phrases[1].debut : B.duree * .4, k = B.p(t, .2, 1.1, 'depasse'), pli = B.p(t, 1.1, 2.2), z = B.p(t, d, d + 1.6);
  ctx.save(); ctx.translate(W * .5, H * .44); ctx.rotate(-.12 + .05 * Math.sin(t)); ctx.scale(k * (1 - .55 * z), k * (1 - .55 * z));
  ctx.shadowColor = 'rgba(0,0,0,.35)'; ctx.shadowBlur = 40; ctx.shadowOffsetY = 24; ctx.fillStyle = '#fff'; ctx.fillRect(-300, -210, 300, 420); ctx.shadowColor = 'transparent';
  ctx.save(); ctx.scale(Math.cos(pli * Math.PI), 1); ctx.fillStyle = pli > .5 ? '#FFD9CC' : '#F6F2FF'; ctx.fillRect(0, -210, 300, 420); ctx.restore(); ctx.restore();
  ctx.save(); ctx.globalAlpha = z; ctx.fillStyle = '#FFF3D6'; ctx.beginPath(); ctx.arc(W * .8, H * .24 + 60 * (1 - z), 150, 0, 7); ctx.fill();
  ctx.setLineDash([18, 18]); ctx.strokeStyle = P.accent; ctx.lineWidth = 8; const p = []; for (let i = 0; i <= 30; i++) { const u = i / 30; p.push([B.lerp(W * .5, W * .73, u), B.lerp(H * .42, H * .3, u) - 160 * Math.sin(u * Math.PI)]); } B.tracer(ctx, p, z); ctx.restore();
  B.texte(ctx, '42 plis', W * .08, H * .66, { taille: 170, graisse: 800, police: B.police.titre, couleur: '#fff', opacite: z });
}
