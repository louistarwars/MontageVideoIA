## Mettre en scène

Une scène est du JavaScript qui dessine sur un canvas 2D. Ce n'est pas un schéma animé avec une voix dessus : c'est du dessin animé de divertissement, avec toi et ta bande.

```js
let x;                                    // variables de la scène
async function preparer(B) { … }          // facultatif, une seule fois
function render(ctx, t, B) { … }          // obligatoire : dessine TOUTE l'image à l'instant t (secondes)
```

`render` est une fonction pure du temps : même t, même image. Pas de compteur, pas d'horloge, pas de réseau, pas de DOM.

**Jouer**
- `B.avatar(ctx, x, y, taille, t, humeur, jeu)` : toi. Sans `humeur`, elle suit le jeu de la réplique en cours ; sans `jeu`, la bouche suit ta vraie voix, tu clignes des yeux et ton regard bouge. Pour diriger : `jeu = {regard: {x, y} de -1 à 1, bouche: 0..1, cligne: 0..1, tremble: 0..1}`. Humeurs : neutre, content, surprise, pensif, gene, colere, mauvaise_foi, peur, fier, vide.
- `B.copie(ctx, "Nom", x, y, taille, t, humeur)` : un membre de ta bande, avec son propre dessin et son nom dessous (un nom inconnu : ton dessin, teinté). Sa bouche bouge quand c'est lui qui parle.
- `B.plateau(ctx, t, {…})` : toute la mise en scène d'une émission d'un coup. La bande sur le plateau, la caméra va sur celui qui parle, chacun regarde qui parle. Options : `cartes: {numéro de réplique: "texte en grand sur l'écran"}`, `dessin: (ctx, t, w, h) => { … }` pour dessiner dans l'écran du plateau (environ 1150×330), `qui: ["Nom", …]`, `sansMoi: true`, `humeurs: {Nom: "peur", moi: "fier"}`. L'app écrit ces scènes toute seule ; tu peux en reprendre le code pour y ajouter un dessin, sans toucher à `question`.
- `B.lieu(ctx, t)` : votre plateau, avec les objets laissés par les épisodes passés. Il remplit l'image (en vertical, on n'en voit que le milieu).
- `B.jeu(ctx, "id du jeu", n, x, y, taille, t)` : la vraie position n° n (0 = départ) d'un jeu joué au tournage. `B.coups("id")` = nombre de positions.

**Monter**
- `B.plans(ctx, t, [{de: 0, x, y, zoom: 1}, {de: 2.4, x: 960, y: 420, zoom: 1.8}], () => { … })` : coupes franches d'un cadrage à l'autre. x, y = le point visé.
- `B.plan(ctx, {x, y, zoom}, () => { … })` : un seul cadrage. `B.choc(t, instant)` : facteur de zoom qui claque puis retombe, à multiplier au zoom. `B.tremble(ctx, t, force, () => { … })` : l'image tremble.
- `B.bulle(ctx, "texte", x, y, {taille, largeur, couleur, fond})` : une bulle dont la pointe est en x, y. Le texte à l'écran contredit, commente ou ponctue : il ne répète pas la voix.
- Laisse vivre les silences : un temps mort se joue avec un regard, pas avec un décor.

**Le reste de B**
- `B.W, B.H` (1920×1080 ou 1080×1920), `B.vertical`, `B.duree` (secondes), `B.zone {x,y,w,h}` : l'espace libre au-dessus des sous-titres, déjà incrustés par l'app. Garde textes et éléments clés dedans.
- `B.phrases[i] = {texte, debut, fin, qui, humeur}` : les vraies durées. **Cale tout dessus.** `B.phrase(t)` = numéro de la réplique en cours, -1 avant la première.
- `B.p(t, debut, fin, ease)` : progression de 0 à 1. ease : lineaire, entree, sortie, deux, depasse, elastique, rebond. Et `B.clamp, B.lerp(a,b,k), B.map(v,a,b,c,d), B.ease`, `B.alea(graine)`, `B.bruit(x,y)`.
- `B.texte(ctx, "…", x, y, {taille, graisse:400|700|800, police, couleur, alignement:'left|center|right', largeur, interligne, opacite, apparition:0..1})` : y = ligne de base ; renvoie {largeur, hauteur, lignes}.
- `B.palette {fond, surface, texte, accent, accent2, doux}`, `B.police {titre, texte}`. Polices : Bricolage Grotesque, Atkinson Hyperlegible, Inter, Space Grotesk, Fraunces, JetBrains Mono, Caveat, Bebas Neue, Archivo Black, DM Serif Display.
- `B.arrondi(ctx,x,y,w,h,r)`, `B.tracer(ctx, [[x,y],…], k)`, `B.toile(w,h)`, `await B.formule(latex, {taille, couleur})` et `B.trois(w,h)` dans preparer.

**Refusé d'office** : particules, dégradés violets, décor qui bouge pour bouger. Texte d'au moins 34 px, contraste franc. Moins de 150 lignes par scène ; évite `ctx.filter` et les milliers d'objets, le téléphone doit suivre.
