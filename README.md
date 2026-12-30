# Bobine Studio

Un studio de montage vidéo en motion design qui tourne entièrement dans le navigateur :
tu écris ton script, tu ajoutes ta voix off, tu décris chaque passage en une phrase,
et Bobine découpe, anime et exporte la vidéo en MP4.

Pas de serveur, pas de compte, pas d'étape de compilation : c'est un site statique.

> Le dossier [`android/`](android/README.md) contient un autre projet : **Le Plateau**, une app Android qui héberge une IA youtubeuse autonome.

## Ce que ça fait

| Étape | Détail |
|---|---|
| Script | Découpe en blocs d'une à deux phrases ; couper, fusionner, réordonner, supprimer (avec annulation). |
| Voix | Import MP3 / WAV / M4A ou enregistrement micro. Les silences sont repérés et raccourcis, puis la voix est répartie sur les blocs en se calant sur les pauses. Les frontières se corrigent à la souris sur la timeline. Sans script, les blocs sont créés d'après les pauses. |
| Animation | Une phrase par bloc. Claude compose une scène JSON (texte animé, compteurs, graphiques, formes, tracés, particules, images). Sans Claude, un réalisateur local fabrique un brouillon en texte animé. |
| Réglages | Formats 16:9, 9:16, 1:1 ; cinq palettes ; transitions ; sous-titres incrustés. |
| Export | MP4 en 720p, 1080p ou 4K, à 30 ou 60 images/s, encodé dans le navigateur (WebCodecs). Repli en enregistrement temps réel si le navigateur n'a pas WebCodecs. |

Le projet en cours (texte, scènes, voix, images) est gardé dans IndexedDB, dans le navigateur.

## Lancer en local

N'importe quel serveur de fichiers statiques convient :

```bash
npx serve .        # ou : python3 -m http.server 8000
```

Puis ouvre l'adresse affichée. Le micro et l'export rapide demandent `localhost` ou HTTPS.

## Mettre en ligne

**GitHub Pages** : dans le dépôt, *Settings → Pages → Build and deployment → Deploy from a branch*,
choisis la branche et le dossier `/ (root)`. Le site est servi tel quel (`.nojekyll` est déjà présent).

**Artifact Claude** : `node tools/build-artifact.mjs` produit `dist/bobine-artifact.html`,
une page en un seul fichier à publier comme artifact. Dans la visionneuse Claude, Bobine
demande les scènes à Claude avec le compte de la personne et enregistre la vidéo via la
confirmation de téléchargement de la visionneuse ; le micro n'y est pas disponible (import de fichier seulement).

## Brancher Claude

| Contexte | Comment |
|---|---|
| Page publiée comme artifact Claude | Rien à régler : la première génération demande l'accord de la personne, puis chaque scène compte dans son usage Claude. |
| Site autonome (GitHub Pages, local) | Bouton « Connecter Claude » : colle une clé API Anthropic. Elle reste dans le `localStorage` du navigateur et n'est envoyée qu'à `api.anthropic.com`. |

Sur un site autonome, le modèle par défaut est `claude-opus-5-5` (modifiable dans la même fenêtre).
Les demandes partent en streaming, avec `fallbacks: "default"` : si le modèle décline une demande,
l'API la rejoue sur le modèle de repli recommandé.

Seuls des textes sont envoyés à Claude : le script du bloc, ses voisins, la description et la palette.
La voix et les images ne quittent pas le navigateur.

## Organisation du code

```
index.html          page d'accueil + studio (deux vues, navigation par #studio)
css/bobine.css      styles, thèmes clair et sombre
js/engine.js        moteur de rendu : scène JSON -> image exacte à l'instant t (Canvas 2D)
js/director.js      découpe du script et brouillons de scènes sans IA
js/demo.js          projet d'exemple (scènes écrites à la main, même format que celles de Claude)
js/audio.js         voix : décodage, repérage des silences, découpe, WAV, mixage
js/exporter.js      export vidéo (WebCodecs + repli MediaRecorder)
js/store.js         sauvegarde locale (IndexedDB, localStorage)
js/ai.js            connexion à Claude et description du format de scène
js/app.js           interface : lecteur, timeline, blocs, dialogues
tools/              fabrication de la page en un seul fichier
vendor/             bibliothèques tierces, non modifiées
```

### Le format de scène

Une scène est un objet JSON déclaratif : un fond, une liste de calques dessinés dans l'ordre,
et des mouvements de caméra facultatifs. Chaque calque a une position, des instants d'apparition
et de disparition, un effet d'entrée et de sortie, un mouvement continu et une liste de
transformations enchaînées. Les couleurs référencent la palette par jeton (`$bg`, `$ink`, `$accent`…),
donc changer de palette recolore toute la vidéo sans rien régénérer.

Le format complet est décrit dans la constante `SPEC` de `js/ai.js` (c'est le texte donné à Claude).
Tout JSON entrant passe par `Engine.sanitizeScene`, qui borne les valeurs, écarte les types inconnus
et n'exécute jamais de code.

## Limites de cette version

- Pas de face caméra ni de piste vidéo : uniquement des vidéos tout en animation.
- Pas de transcription : la voix est répartie sur les blocs d'après les pauses, pas d'après les mots.
- Les sous-titres suivent le texte du script, répartis sur la durée du bloc (pas de calage mot à mot).
- Un seul projet à la fois, gardé dans le navigateur ; pas de synchronisation entre appareils.
- L'export rapide demande un navigateur avec WebCodecs (Chrome, Edge, Firefox et Safari récents).

## Bibliothèques tierces

| Fichier | Projet | Licence |
|---|---|---|
| `vendor/mediabunny.bobine.min.js` | [Mediabunny](https://github.com/Vanilagy/mediabunny) 1.64.0, réduit aux exports utilisés | MPL-2.0 |
| `vendor/anthropic-sdk.min.mjs` | [SDK Anthropic TypeScript](https://github.com/anthropics/anthropic-sdk-typescript) 1.8.0, bundle navigateur | Apache-2.0 |

Polices chargées depuis Google Fonts : Bricolage Grotesque, Instrument Sans, Instrument Serif, DM Mono (licence OFL).
