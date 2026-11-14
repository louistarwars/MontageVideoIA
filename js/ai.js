/* Bobine — connexion à Claude.
   Deux voies, le même prompt :
   - dans la visionneuse Claude (page publiée comme artifact) : la page demande à Claude avec le compte de la personne ;
   - sur un site autonome : SDK Anthropic dans le navigateur, avec la clé API que la personne colle dans les réglages.
   Sans l'une ni l'autre, le studio reste sur les brouillons du réalisateur local. */
window.Bobine = window.Bobine || {};
(function (B) {
  'use strict';

  const MODELS = [
    { id: 'claude-opus-5-5', label: 'Claude Opus 5.5', hint: 'recommandé' },
    { id: 'claude-fable-5-2', label: 'Claude Fable 5.2', hint: 'le plus poussé, plus lent' },
    { id: 'claude-sonnet-5-5', label: 'Claude Sonnet 5.5', hint: 'plus rapide' },
    { id: 'claude-haiku-5-5', label: 'Claude Haiku 5.5', hint: 'le plus rapide' },
  ];
  const DEFAULT_MODEL = 'claude-opus-5-5';
  /* Modèles pour lesquels l'API sait relancer une demande refusée sur un modèle de repli. */
  const WITH_FALLBACK = new Set(['claude-opus-5-5', 'claude-fable-5-2', 'claude-sonnet-5-5']);

  let sample = null; /* fonction fournie par la visionneuse Claude, ou null */
  let ready = null;

  function init() {
    if (ready) return ready;
    ready = (async () => {
      if (window.claude && typeof window.claude.use === 'function') {
        try {
          sample = await window.claude.use('sample');
        } catch (e) {
          sample = null;
        }
      }
      return mode();
    })();
    return ready;
  }
  const hosted = () => !!window.claude;
  const apiKey = () => (hosted() ? '' : B.Store.pref.get('cle', ''));
  const model = () => {
    const m = B.Store.pref.get('modele', DEFAULT_MODEL);
    return MODELS.some((x) => x.id === m) ? m : DEFAULT_MODEL;
  };
  /** 'app' (compte Claude de la personne), 'api' (clé API), ou 'local' (pas d'IA). */
  function mode() {
    if (sample) return 'app';
    if (apiKey()) return 'api';
    return 'local';
  }

  /* ---------- Le format de scène, expliqué à Claude ---------- */
  const SPEC = `Tu es le réalisateur de motion design de Bobine, un studio de montage vidéo. On te donne un passage de script (un « bloc ») lu par une voix off, et l'animation que l'auteur veut voir pendant ce passage. Tu écris UNE scène animée au format JSON décrit ci-dessous. Un moteur Canvas 2D la joue à l'écran, calée sur la voix.

# Repère
- Canvas virtuel en pixels, origine en haut à gauche. Sa taille t'est donnée avec le bloc.
- x, y d'un calque désignent son CENTRE (sauf mention contraire).
- Le temps est en secondes depuis le début du bloc. La durée du bloc t'est donnée : tout doit tenir dedans.

# Scène
{ "bg": {...}, "layers": [...], "camera": [...] }
- bg : { "color": C } ou { "gradient": [C, C], "angle": 135 } (ajoute "radial": true pour un dégradé circulaire). Options : "pattern": "none|grid|dots|lines|rays", "patternOpacity": 0.06, "vignette": true.
- camera (facultatif) : mouvements d'ensemble, par ex. [{ "t": 0, "dur": 4, "to": { "zoom": 1.08 }, "ease": "linear" }]. Clés de "to" : zoom, x, y (point visé), rot.

# Couleurs (C)
Jetons de la palette du projet : "$bg", "$bg2", "$ink" (texte), "$muted", "$accent", "$accent2", "$accent3". Utilise-les en priorité : l'auteur peut changer de palette après coup. Un hex ("#RRGGBB") est permis quand la couleur a un sens précis (un cœur rouge, une feuille verte, du papier blanc).

# Calques — dessinés dans l'ordre, le dernier au-dessus
Champs communs :
- "type", "x", "y", "rot" (degrés), "scale", "opacity"
- "t0" : instant d'apparition (défaut 0) ; "t1" : instant de disparition (défaut : fin du bloc)
- "in": { "fx": F, "dur": 0.5 } et "out": { "fx": F, "dur": 0.35 } — F parmi : fade, pop, zoom, slide-up, slide-down, slide-left, slide-right, drop, spin, wipe, type (texte tapé à la machine), draw (line et path : tracé progressif)
- "loop": { "fx": "float|pulse|wiggle|spin|blink|shake", "amp": n, "period": s } — mouvement continu
- "anim": [{ "t": 1.2, "dur": 0.6, "to": { ... }, "ease": "in-out" }] — transformations enchaînées, chacune part de l'état laissé par la précédente. Clés de "to" : x, y, scale, rot, opacity, w, h, r, size, arc
- "shadow": { "color": C, "blur": 30, "y": 12 }
- ease : linear, in, out, in-out, out-back, in-back, out-elastic, out-bounce, out-expo

Types :
- text : "text", "size" (px), "font": "display|sans|serif|mono", "weight" (100-900), "color", "align": "left|center|right" (x devient le bord gauche, le centre ou le bord droit), "maxw" (largeur avant retour à la ligne), "lh", "ls" (espacement), "upper": true, "split": "word|char|line" avec "stagger" (l'effet "in" joue alors unité par unité), "bg": C (surlignage derrière le texte), "stroke" + "sw" (contour). "\\n" force un retour à la ligne.
- counter : nombre qui défile. "from", "to", "decimals", "prefix", "suffix", "dur", "ease", plus le style de text.
- emoji : "char", "size".
- rect : "w", "h", "r" (arrondi), "fill", "stroke", "sw", "ax", "ay" (ancre de 0 à 1 ; avec "ax": 0, x désigne le bord gauche : pratique pour une barre qui grandit par anim sur w).
- circle : "r", "fill", "stroke", "sw", "arc" (de 0 à 1 : portion tracée depuis le haut ; un anneau de progression = stroke + anim sur arc).
- poly : "sides", "r", "inner" (inférieur à 1 = étoile), "fill", "stroke", "sw".
- line : "points": [[x, y], ...] en coordonnées absolues (laisse x et y du calque à 0), "stroke", "sw", "arrow": true, "smooth": true, "dash": [a, b].
- path : "d" (tracé SVG ; ses coordonnées sont relatives au centre x, y du calque), "fill", "stroke", "sw". Sert à dessiner un pictogramme ou une forme sur mesure.
- chart : "kind": "bars|line|donut", "w", "h", "data": [{ "label", "value", "color" }], "colors", "unit", "showValues", "dur", "center" (texte au centre d'un donut). S'anime tout seul à partir de t0.
- particles : "kind": "confetti|sparks|snow|bubbles|stars|rain|dust", "count", "colors", "speed", "size" ; "burst": true = explosion depuis x, y à t0.
- image : "asset" (nom d'une image fournie par l'auteur), "w", "h", "r", "fit": "contain|cover".
- group : "layers": [...] — les enfants se placent par rapport au centre du groupe et suivent ses transformations et ses animations. Les temps des enfants restent comptés depuis le début du bloc.

# Ce qui fait une bonne scène
- Elle montre l'idée, elle ne recopie pas la phrase. Peu de texte à l'écran : quelques mots forts, dans la langue du script. Le reste, ce sont des formes, des pictogrammes, des compteurs, des schémas qui bougent.
- Si l'auteur décrit une animation, réalise celle-là, avec ses éléments et dans son ordre. S'il n'en décrit pas, invente une idée visuelle simple et juste pour ce passage.
- Rythme : les éléments entrent l'un après l'autre, dans l'ordre où la voix les évoque. Il se passe quelque chose toutes les 0,5 à 1 seconde. Garde le dernier tiers de seconde calme.
- Lisibilité : texte principal d'au moins 6 % de la hauteur du canvas, marges d'au moins 5 % sur les bords, aucun chevauchement involontaire, bon contraste avec le fond.
- Compose avec rect, circle, poly, line et path. Un emoji bien choisi peut servir d'illustration, mais pas à lui seul toute la scène.
- Entre 8 et 40 calques.

# Réponse
Réponds uniquement par l'objet JSON de la scène : pas de phrase autour, pas de balise de code.`;

  const quote = (s) => '« ' + String(s || '').replace(/\s+/g, ' ').trim() + ' »';

  function taskFor(o) {
    const th = B.Engine.THEMES[o.project.theme] || B.Engine.THEMES.minuit;
    const blocks = o.project.blocks;
    const i = o.index;
    const b = blocks[i];
    const lines = [
      '# Projet',
      `Canvas : ${o.w} × ${o.h} px (format ${o.project.format}).`,
      `Palette « ${th.name} » : $bg ${th.bg}, $bg2 ${th.bg2}, $ink ${th.ink}, $muted ${th.muted}, $accent ${th.accent}, $accent2 ${th.accent2}, $accent3 ${th.accent3}.`,
      o.assets && o.assets.length ? 'Images fournies par l’auteur : ' + o.assets.map((a) => `"${a.name}" (${a.w} × ${a.h})`).join(', ') + '.' : 'Aucune image fournie.',
      '',
      `# Bloc ${i + 1} sur ${blocks.length} — durée ${o.dur.toFixed(1)} s`,
      'Texte lu par la voix : ' + quote(b.text),
    ];
    if (i > 0) lines.push('Bloc précédent : ' + quote(blocks[i - 1].text));
    if (i < blocks.length - 1) lines.push('Bloc suivant : ' + quote(blocks[i + 1].text));
    lines.push(b.desc && b.desc.trim() ? 'Animation voulue par l’auteur : ' + quote(b.desc) : 'L’auteur n’a pas décrit d’animation : propose ta propre idée.');
    if (o.feedback && o.current) {
      lines.push('', '# Retouche', 'Voici la scène actuelle :', JSON.stringify(o.current), 'Retour de l’auteur : ' + quote(o.feedback), 'Applique ce retour et renvoie la scène entière, modifiée.');
    }
    return lines.join('\n');
  }

  /* ---------- Lecture tolérante de la réponse ---------- */
  function parseJson(text) {
    const t = String(text || '').trim();
    const tries = [t];
    const fence = t.match(/```(?:json)?\s*([\s\S]*?)```/);
    if (fence) tries.push(fence[1]);
    const a = t.search(/[[{]/), z = Math.max(t.lastIndexOf('}'), t.lastIndexOf(']'));
    if (a >= 0 && z > a) tries.push(t.slice(a, z + 1));
    for (const s of tries) {
      try {
        return JSON.parse(s);
      } catch (e) { /* essai suivant */ }
    }
    throw fail('La réponse de Claude n’était pas un JSON lisible. Relance la génération.');
  }
  function fail(message, code) {
    const e = new Error(message);
    e.friendly = true;
    e.code = code || 'erreur';
    return e;
  }

  const APP_ERRORS = {
    not_granted: 'Tu n’as pas autorisé cette page à utiliser Claude. Bobine reste sur les brouillons locaux.',
    sampling_disabled: 'Claude n’est pas disponible sur ce compte. Bobine reste sur les brouillons locaux.',
    rate_limited: 'Trop de demandes d’un coup, ou limite d’usage atteinte. Réessaie dans un moment.',
    session_expired: 'Ta session Claude a expiré : reconnecte-toi, puis relance.',
    refused: 'Claude a décliné cette demande. Reformule la description du bloc.',
    prompt_too_large: 'Ce bloc est trop long pour être traité d’un coup. Découpe-le.',
    invalid_json: 'La réponse de Claude n’était pas un JSON lisible. Relance la génération.',
    cancelled: 'Génération annulée.',
  };
  const PERMANENT = new Set(['not_granted', 'sampling_disabled', 'not_declared', 'capability_disabled', 'capability_removed']);

  async function askApp(prompt, opt) {
    try {
      return await sample.json(prompt, { cache: false, signal: opt.signal, modelTier: opt.quick ? 'quick' : 'default' });
    } catch (e) {
      const code = e && e.code;
      if (PERMANENT.has(code)) sample = null; /* on ne redemande pas : retour aux brouillons locaux */
      throw fail(APP_ERRORS[code] || 'Claude n’a pas pu répondre (incident passager). Relance la génération.', code);
    }
  }

  let sdk = null;
  async function askApi(prompt, opt) {
    if (!sdk) {
      try {
        sdk = (await import(new URL('vendor/anthropic-sdk.min.mjs', document.baseURI).href)).default;
      } catch (e) {
        throw fail('Le module de connexion à Claude n’a pas pu se charger. Vérifie ta connexion.');
      }
    }
    const Anthropic = sdk;
    const client = new Anthropic({ apiKey: apiKey(), dangerouslyAllowBrowser: true });
    const id = model();
    const params = {
      model: id,
      max_tokens: 16000,
      output_config: { effort: 'medium' },
      messages: [{ role: 'user', content: prompt }],
    };
    /* Les règles du format de scène ne changent jamais : en consigne système, elles profitent du cache de prompt. */
    if (!opt.noSpec) params.system = [{ type: 'text', text: SPEC, cache_control: { type: 'ephemeral' } }];
    let message;
    try {
      /* Si les garde-fous du modèle déclinent la demande, l'API la rejoue sur le modèle de repli recommandé. */
      const stream = WITH_FALLBACK.has(id)
        ? client.beta.messages.stream({ ...params, betas: ['server-side-fallback-2026-07-01'], fallbacks: 'default' }, { signal: opt.signal })
        : client.messages.stream(params, { signal: opt.signal });
      message = await stream.finalMessage();
    } catch (e) {
      if (opt.signal && opt.signal.aborted) throw fail(APP_ERRORS.cancelled, 'cancelled');
      if (e instanceof Anthropic.AuthenticationError) throw fail('Clé API refusée. Vérifie-la dans les réglages IA.', 'auth');
      if (e instanceof Anthropic.PermissionDeniedError) throw fail('Cette clé API n’a pas accès à ce modèle. Choisis-en un autre dans les réglages IA.', 'auth');
      if (e instanceof Anthropic.RateLimitError) throw fail('Limite de débit de ta clé API atteinte. Réessaie dans un moment.', 'rate_limited');
      if (e instanceof Anthropic.BadRequestError) throw fail('L’API a rejeté la demande : ' + e.message, 'bad_request');
      if (e instanceof Anthropic.APIConnectionError) throw fail('Impossible de joindre l’API de Claude. Vérifie ta connexion.', 'network');
      if (e instanceof Anthropic.APIError) throw fail(`L’API de Claude a répondu par une erreur ${e.status || ''}. Réessaie dans un moment.`, 'api');
      throw fail('La demande à Claude a échoué : ' + (e && e.message ? e.message : 'erreur inconnue'));
    }
    if (message.stop_reason === 'refusal') throw fail(APP_ERRORS.refused, 'refused');
    if (message.stop_reason === 'max_tokens') throw fail('La scène demandée est trop longue. Simplifie la description du bloc.', 'max_tokens');
    const text = message.content.filter((b) => b.type === 'text').map((b) => b.text).join('');
    return parseJson(text);
  }

  function ask(prompt, opt) {
    opt = opt || {};
    if (mode() === 'app') return askApp(SPEC_FOR_APP(prompt, opt), opt);
    if (mode() === 'api') return askApi(prompt, opt);
    return Promise.reject(fail('Claude n’est pas connecté.', 'local'));
  }
  /* Dans la visionneuse il n'y a pas de consigne système : les règles voyagent avec la demande. */
  const SPEC_FOR_APP = (prompt, opt) => (opt.noSpec ? prompt : SPEC + '\n\n' + prompt);

  /**
   * Demande à Claude la scène d'un bloc.
   * o : { project, index, w, h, dur, assets: [{name,w,h}], feedback?, current?, signal? }
   */
  async function generateScene(o) {
    const raw = await ask(taskFor(o), { signal: o.signal });
    try {
      return B.Engine.sanitizeScene(raw, o.w, o.h, o.dur);
    } catch (e) {
      throw fail(e.message + ' Relance la génération.', 'invalid_scene');
    }
  }

  /** Propose une description d'animation pour chaque bloc qui n'en a pas. Retourne un tableau aligné sur les blocs. */
  async function suggestIdeas(project, signal) {
    const list = project.blocks.map((b, i) => `${i + 1}. ${quote(b.text)}${b.desc && b.desc.trim() ? ' — déjà décrit : ' + quote(b.desc) : ''}`).join('\n');
    const prompt = `Voici le script d'une vidéo en motion design, découpé en blocs. Pour chaque bloc, propose en UNE phrase concrète l'animation à montrer pendant que la voix le lit : des formes, des objets, des chiffres ou des schémas qui bougent, pas une simple reprise du texte. Varie les idées d'un bloc à l'autre et garde un fil visuel cohérent. Pour un bloc déjà décrit, renvoie sa description telle quelle.

${list}

Réponds uniquement par un tableau JSON de ${project.blocks.length} chaînes, dans l'ordre des blocs. Exemple : ["Un compteur qui grimpe à 10 000 avec des confettis.", "Deux colonnes qui se comparent, la seconde dépasse la première."]`;
    const out = await ask(prompt, { signal, noSpec: true });
    if (!Array.isArray(out)) throw fail('Claude n’a pas renvoyé la liste attendue. Relance.', 'invalid_json');
    return project.blocks.map((b, i) => (typeof out[i] === 'string' ? out[i].trim().slice(0, 400) : ''));
  }

  B.AI = { init, mode, hosted, model, MODELS, DEFAULT_MODEL, generateScene, suggestIdeas, SPEC, taskFor, parseJson };
})(window.Bobine);
