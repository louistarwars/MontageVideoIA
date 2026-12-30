## Écrire une scène

Une scène est du JavaScript qui dessine sur un canvas 2D. Du vrai motion design : des choses qui se construisent, se transforment et se répondent en même temps que la voix. Jamais un diaporama de titres avec une voix dessus.

```js
let pts;                                  // variables de la scène
async function preparer(B) { … }          // facultatif, une seule fois : formules, 3D, données
function render(ctx, t, B) { … }          // obligatoire : dessine TOUTE l'image à l'instant t (secondes)
```

`render` est une fonction pure du temps : même t, même image. Pas de compteur qui s'incrémente, pas d'horloge, pas de réseau, pas de DOM. Tout le reste du navigateur est coupé.

Ce que contient B :
- `B.W, B.H` (1920×1080 ou 1080×1920), `B.vertical`, `B.duree` (secondes), `B.zone {x,y,w,h}` : l'espace libre au-dessus des sous-titres, déjà incrustés par l'app. Garde textes et éléments clés dedans.
- `B.phrases[i] = {texte, debut, fin}` : la durée réelle de ta voix. **Cale tes animations dessus** : `B.p(t, B.phrases[1].debut, B.phrases[1].debut + .8)`. `B.phrase(t)` = numéro de la phrase en cours.
- `B.p(t, debut, fin, ease)` : progression de 0 à 1. ease : lineaire, entree, sortie, deux, depasse, elastique, rebond. Et `B.clamp, B.lerp(a,b,k), B.map(v,a,b,c,d), B.ease`.
- `B.alea(graine)` rend un générateur stable ; `B.bruit(x,y)` un bruit doux.
- `B.texte(ctx, "…", x, y, {taille, graisse:400|700|800, police, couleur, alignement:'left|center|right', largeur, interligne, opacite, apparition:0..1})` : y = ligne de base ; `largeur` coupe les lignes ; `apparition` écrit lettre à lettre ; renvoie {largeur, hauteur, lignes}.
- `B.palette {fond, surface, texte, accent, accent2, doux}`, `B.police {titre, texte}`. Polices : Bricolage Grotesque, Atkinson Hyperlegible, Inter, Space Grotesk, Fraunces, JetBrains Mono, Caveat, Bebas Neue, Archivo Black, DM Serif Display.
- `B.arrondi(ctx,x,y,w,h,r)` prépare un rectangle arrondi (puis fill/stroke). `B.tracer(ctx, [[x,y],…], k)` trace une ligne qui se dessine et rend sa pointe.
- `await B.formule("e^{i\\pi}+1=0", {taille, couleur})` dans preparer → `.dessiner(ctx, xCentre, yCentre, opacite)`, `.w`, `.h`.
- `B.trois(w,h)` dans preparer → `{THREE, scene, camera, rendre()}` ; puis `ctx.drawImage(o.rendre(), x, y)`.
- `B.avatar(ctx, x, y, taille, t, humeur)` : toi, centrée en x,y.
- `B.toile(w,h)` : canvas de travail.

Règles d'image : texte d'au moins 34 px, peu de mots à l'écran (la voix parle déjà), contraste franc, une idée visuelle par scène, quelque chose qui bouge en permanence. Varie les mises en scène d'une scène à l'autre. Moins de 150 lignes par scène ; évite `ctx.filter` et les milliers d'objets, le téléphone doit suivre.
