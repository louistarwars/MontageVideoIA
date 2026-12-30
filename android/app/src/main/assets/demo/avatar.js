function dessiner(ctx, t, humeur, B, jeu) {
  const P = B.palette, cligne = jeu ? 1 - .92 * jeu.cligne : 1, ouverte = jeu ? jeu.bouche : 0, f = Math.sin(t * 2) * 10;
  ctx.translate(0, f);
  ctx.fillStyle = P.accent; ctx.beginPath(); ctx.moveTo(180, 300); ctx.lineTo(650, 130); ctx.lineTo(830, 560); ctx.lineTo(620, 860); ctx.lineTo(210, 760); ctx.closePath(); ctx.fill();
  ctx.fillStyle = 'rgba(255,255,255,.28)'; ctx.beginPath(); ctx.moveTo(180, 300); ctx.lineTo(650, 130); ctx.lineTo(480, 420); ctx.closePath(); ctx.fill();
  ctx.fillStyle = 'rgba(28,20,51,.22)'; ctx.beginPath(); ctx.moveTo(830, 560); ctx.lineTo(620, 860); ctx.lineTo(600, 600); ctx.closePath(); ctx.fill();
  ctx.fillStyle = '#fff'; for (const x of [400, 590]) { ctx.beginPath(); ctx.ellipse(x, 480, 58, 72 * cligne, 0, 0, 7); ctx.fill(); }
  ctx.fillStyle = P.texte; for (const x of [408, 598]) { ctx.beginPath(); ctx.ellipse(x, 490, 26, 32 * cligne, 0, 0, 7); ctx.fill(); }
  ctx.strokeStyle = P.texte; ctx.lineWidth = 18; ctx.lineCap = 'round'; ctx.beginPath();
  if (humeur === 'surprise' || ouverte > .12) ctx.ellipse(500, 640, 46, 14 + 46 * Math.max(ouverte, humeur === 'surprise' ? .6 : 0), 0, 0, 7); else if (humeur === 'colere' || humeur === 'gene' || humeur === 'peur') ctx.arc(500, 700, 60, Math.PI + .4, -.4); else ctx.arc(500, 590, 70, .35, Math.PI - .35); ctx.stroke();
}
