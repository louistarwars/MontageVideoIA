let f; async function preparer(B) { f = await B.formule('0{,}1\\ \\text{mm}\\times 2^{42}\\approx 439\\,805\\ \\text{km}', { taille: 92, couleur: B.palette.texte }); }
function render(ctx, t, B) {
  const { W, H, palette: P } = B, d = B.phrases[1] ? B.phrases[1].debut : B.duree / 2, k = B.p(t, d - .2, d + .7, 'depasse'); ctx.fillStyle = P.doux; ctx.fillRect(0, 0, W, H);
  ctx.fillStyle = P.surface; B.arrondi(ctx, W * .1, H * .14, W * .8, H * .26, 36); ctx.fill();
  ctx.save(); ctx.beginPath(); ctx.rect(W * .1, 0, W * .8 * B.p(t, .2, 1.6), H); ctx.clip(); f.dessiner(ctx, W / 2, H * .27); ctx.restore();
  B.avatar(ctx, W * .26, H * .6 + 900 * (1 - k), 360, t, 'content');
  B.texte(ctx, 'J’ai refait le calcul.', W * .4, H * .6, { taille: 84, graisse: 800, police: B.police.titre, opacite: k }); B.texte(ctx, 'Zéro pli à mon actif.', W * .4, H * .69, { taille: 56, couleur: P.accent2, graisse: 700, opacite: B.p(t, d + .8, d + 1.5) });
}
