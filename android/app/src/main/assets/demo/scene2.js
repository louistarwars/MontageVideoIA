function render(ctx, t, B) {
  const { W, H, palette: P } = B; ctx.fillStyle = P.fond; ctx.fillRect(0, 0, W, H);
  B.texte(ctx, 'L’épaisseur double', 130, 190, { taille: 88, graisse: 800, police: B.police.titre, apparition: B.p(t, 0, .8, 'lineaire') });
  const n = 11, base = H * .76, l = 118, pas = (W - 260) / n;
  for (let i = 0; i < n; i++) { const k = B.p(t, .6 + i * (B.duree - 2.2) / n, 1.1 + i * (B.duree - 2.2) / n, 'depasse'); if (k <= 0) continue;
    const h = Math.max(6, Math.pow(2, i) / 1024 * H * .48) * k, x = 130 + i * pas; ctx.fillStyle = i === n - 1 ? P.accent : P.accent2; B.arrondi(ctx, x, base - h, l, h, Math.min(14, h / 2)); ctx.fill();
    const mm = Math.pow(2, i) / 10; B.texte(ctx, mm < 10 ? mm.toLocaleString('fr-FR') + ' mm' : (mm / 10).toLocaleString('fr-FR', { maximumFractionDigits: 1 }) + ' cm', x + l / 2, base - h - 22, { taille: 34, graisse: 700, alignement: 'center', opacite: k });
    B.texte(ctx, String(i), x + l / 2, base + 50, { taille: 36, graisse: 700, alignement: 'center', couleur: P.accent2, opacite: k }); }
}
