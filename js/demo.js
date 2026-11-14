/* Bobine — projet d'exemple.
   Six blocs qui racontent le fonctionnement du studio. Les scènes sont écrites à la main
   dans le même format JSON que celles que Claude génère : elles servent de démonstration
   sur la page d'accueil et de point de départ dans le studio. */
window.Bobine = window.Bobine || {};
(function (B) {
  'use strict';
  const W = 1920, H = 1080;
  const kicker = (label) => ({ type: 'text', text: label, x: 960, y: 96, size: 30, font: 'mono', weight: 500, color: '$muted', ls: 5, upper: true, in: { fx: 'fade', dur: 0.4 } });

  function sceneScript() {
    const widths = [400, 360, 410, 300, 390, 340, 400, 250, 380];
    const sheet = [{ type: 'rect', x: 0, y: 0, w: 520, h: 660, r: 26, fill: '#FFFFFF', shadow: { color: 'rgba(0,0,0,0.38)', blur: 60, y: 26 } }];
    widths.forEach((w, i) => sheet.push({ type: 'rect', x: -200, y: -250 + i * 62, ax: 0, w, h: 20, r: 10, fill: i % 3 === 0 ? '#8F98B8' : '#C9CEDD', t0: 0.35 + i * 0.07, in: { fx: 'wipe', dur: 0.3 } }));
    const blocks = [];
    ['$accent', '$accent2', '$accent3'].forEach((c, i) => {
      blocks.push({ type: 'rect', x: 560, y: 320 + i * 220, w: 520, h: 196, r: 24, fill: c, rot: [-3, 2, -2][i], t0: 2.3 + i * 0.12, in: { fx: 'pop', dur: 0.45 }, anim: [{ t: 3.1, dur: 0.5, to: { rot: 0 }, ease: 'out-back' }] });
      blocks.push({ type: 'text', text: 'BLOC ' + (i + 1), x: 560, y: 320 + i * 220, size: 54, font: 'mono', weight: 500, color: '$bg', ls: 4, t0: 2.4 + i * 0.12, in: { fx: 'fade', dur: 0.3 } });
    });
    return {
      w: W, h: H, dur: 4.2,
      bg: { gradient: ['$bg', '$bg2'], angle: 140, pattern: 'grid', patternOpacity: 0.06 },
      camera: [{ t: 0, dur: 4.2, to: { zoom: 1.05 }, ease: 'linear' }],
      layers: [
        kicker('01 — Script'),
        { type: 'group', x: 560, y: 540, rot: -4, t1: 2.45, in: { fx: 'slide-up', dur: 0.5 }, out: { fx: 'fade', dur: 0.2 }, layers: sheet },
        { type: 'line', points: [[280, 430], [840, 430]], stroke: '$accent3', sw: 6, dash: [18, 14], t0: 1.45, t1: 2.45, in: { fx: 'draw', dur: 0.75 }, out: { fx: 'fade', dur: 0.15 } },
        { type: 'line', points: [[280, 650], [840, 650]], stroke: '$accent3', sw: 6, dash: [18, 14], t0: 1.6, t1: 2.45, in: { fx: 'draw', dur: 0.75 }, out: { fx: 'fade', dur: 0.15 } },
        { type: 'emoji', char: '✂️', x: 250, y: 540, size: 170, t0: 1.3, t1: 2.5, in: { fx: 'pop', dur: 0.3 }, out: { fx: 'fade', dur: 0.2 }, anim: [{ t: 1.45, dur: 0.85, to: { x: 880 }, ease: 'in-out' }] },
        ...blocks,
        { type: 'text', text: 'Ton script,', x: 1340, y: 450, size: 132, split: 'word', t0: 0.25, in: { fx: 'slide-up', dur: 0.45 } },
        { type: 'text', text: 'en blocs.', x: 1340, y: 610, size: 164, color: '$accent', split: 'char', stagger: 0.04, t0: 2.35, in: { fx: 'pop', dur: 0.45 } },
      ],
    };
  }

  function sceneVoice() {
    const bar = (x, i, k) => ({ type: 'rect', x, y: 0, w: 16, h: 44 + 190 * Math.abs(Math.sin(i * 1.7 + k) * Math.cos(i * 0.63 + k * 2)), r: 8, fill: '$ink', t0: 0.3 + i * 0.03, in: { fx: 'zoom', dur: 0.25 } });
    const chunk = (x, n, k, dx) => ({ type: 'group', x, y: 640, anim: [{ t: 2.5, dur: 0.6, to: { x: x + dx }, ease: 'out-back' }], layers: Array.from({ length: n }, (_, i) => bar(i * 28, i, k)) });
    const gap = (x, w, t0) => ({
      type: 'group', x, y: 640, t0, t1: 2.6, in: { fx: 'fade', dur: 0.3 }, out: { fx: 'zoom', dur: 0.25 }, layers: [
        { type: 'rect', x: 0, y: 0, w, h: 250, r: 20, fill: '$accent3', opacity: 0.2 },
        { type: 'rect', x: 0, y: 0, w, h: 250, r: 20, stroke: '$accent3', sw: 5 },
        { type: 'text', text: 'silence', x: 0, y: 0, size: 30, font: 'mono', weight: 500, color: '$accent3' },
      ],
    });
    return {
      w: W, h: H, dur: 4.6,
      bg: { gradient: ['$bg2', '$bg'], angle: 180, pattern: 'dots', patternOpacity: 0.07 },
      layers: [
        kicker('02 — Voix'),
        { type: 'text', text: 'Ta voix,', x: 960, y: 250, size: 120, split: 'word', t0: 0.1, in: { fx: 'slide-up', dur: 0.45 } },
        { type: 'text', text: 'sans les blancs.', x: 960, y: 385, size: 120, color: '$accent2', split: 'word', t0: 0.5, in: { fx: 'slide-up', dur: 0.45 } },
        chunk(300, 12, 0.3, 140),
        chunk(800, 14, 1.1, -10),
        chunk(1340, 10, 2.2, -140),
        gap(710, 140, 1.5),
        gap(1255, 120, 1.7),
        { type: 'rect', x: 440, y: 640, w: 8, h: 330, r: 4, fill: '$accent', t0: 3.1, in: { fx: 'zoom', dur: 0.2 }, anim: [{ t: 3.1, dur: 1.5, to: { x: 1480 }, ease: 'linear' }] },
        { type: 'counter', x: 960, y: 900, size: 76, prefix: '−', from: 0, to: 22, suffix: ' s de silence', dur: 0.8, color: '$accent3', t0: 2.7, in: { fx: 'pop', dur: 0.4 } },
      ],
    };
  }

  function sceneStoryboard() {
    return {
      w: W, h: H, dur: 4.6,
      bg: { gradient: ['$bg', '$bg2'], angle: 110, pattern: 'lines', patternOpacity: 0.04 },
      layers: [
        kicker('03 — Storyboard'),
        { type: 'text', text: 'Une phrase', x: 960, y: 260, size: 136, split: 'word', t0: 0.1, in: { fx: 'slide-up', dur: 0.45 } },
        { type: 'text', text: 'par bloc.', x: 960, y: 410, size: 136, color: '$accent', split: 'word', t0: 0.45, in: { fx: 'slide-up', dur: 0.45 } },
        { type: 'rect', x: 960, y: 690, w: 1420, h: 170, r: 40, fill: '$bg2', stroke: '$muted', sw: 4, t0: 0.7, in: { fx: 'zoom', dur: 0.4 }, shadow: { color: 'rgba(0,0,0,0.3)', blur: 50, y: 20 } },
        { type: 'text', text: 'Un compteur qui grimpe à 10 000 abonnés, avec des confettis', x: 310, y: 690, size: 40, font: 'mono', weight: 500, align: 'left', maxw: 1040, lh: 1.3, t0: 1, in: { fx: 'type', dur: 2 } },
        { type: 'group', x: 1520, y: 690, t0: 0.9, in: { fx: 'pop', dur: 0.4 }, anim: [{ t: 3.3, dur: 0.1, to: { scale: 0.9 } }, { t: 3.4, dur: 0.25, to: { scale: 1 }, ease: 'out-back' }], layers: [
          { type: 'rect', x: 0, y: 0, w: 250, h: 104, r: 52, fill: '$accent' },
          { type: 'text', text: 'Générer', x: 0, y: 0, size: 40, font: 'sans', weight: 700, color: '$bg' },
        ] },
        { type: 'circle', x: 1520, y: 690, r: 60, stroke: '$accent', sw: 7, t0: 3.35, t1: 4.1, anim: [{ t: 3.35, dur: 0.7, to: { r: 230, opacity: 0 }, ease: 'out' }] },
        { type: 'path', d: 'M0 0 L0 62 L16 48 L28 76 L40 70 L28 44 L48 44 Z', x: 1780, y: 960, scale: 1.5, fill: '#FFFFFF', stroke: '#10131C', sw: 4, t0: 2.5, in: { fx: 'fade', dur: 0.2 }, anim: [{ t: 2.6, dur: 0.7, to: { x: 1545, y: 705 }, ease: 'in-out' }] },
        { type: 'emoji', char: '✨', x: 1690, y: 560, size: 120, t0: 3.5, in: { fx: 'pop', dur: 0.4 }, loop: { fx: 'wiggle', amp: 10, period: 1 } },
      ],
    };
  }

  function sceneResult() {
    return {
      w: W, h: H, dur: 4.2,
      bg: { gradient: ['$bg2', '$bg'], radial: true, pattern: 'rays', patternOpacity: 0.05 },
      camera: [{ t: 0, dur: 4.2, to: { zoom: 1.07 }, ease: 'linear' }],
      layers: [
        { type: 'circle', x: 960, y: 480, r: 380, stroke: '$accent2', sw: 10, opacity: 0.5, arc: 0, anim: [{ t: 0.2, dur: 1.8, to: { arc: 1 }, ease: 'out-expo' }] },
        { type: 'counter', x: 960, y: 470, size: 330, from: 0, to: 10000, dur: 1.8, color: '$accent', t0: 0.2, in: { fx: 'zoom', dur: 0.35 }, maxw: 1800 },
        { type: 'text', text: 'abonnés', x: 960, y: 730, size: 118, split: 'char', stagger: 0.05, t0: 1, in: { fx: 'pop', dur: 0.4 } },
        { type: 'particles', kind: 'confetti', burst: true, x: 960, y: 470, count: 150, t0: 1.9, seed: 21 },
        { type: 'emoji', char: '🎉', x: 1570, y: 290, size: 190, t0: 2, in: { fx: 'pop', dur: 0.5 }, loop: { fx: 'wiggle', amp: 9, period: 1.2 } },
        { type: 'emoji', char: '🔔', x: 350, y: 760, size: 150, t0: 2.2, in: { fx: 'drop', dur: 0.7 }, loop: { fx: 'wiggle', amp: 12, period: 0.9 } },
      ],
    };
  }

  function sceneSettings() {
    const frames = [
      { x: 520, w: 430, h: 242, label: '16:9' },
      { x: 960, w: 200, h: 356, label: '9:16' },
      { x: 1380, w: 290, h: 290, label: '1:1' },
    ];
    const layers = [kicker('04 — Réglages'), { type: 'text', text: 'Tout se règle.', x: 960, y: 215, size: 112, split: 'word', t0: 0.1, in: { fx: 'slide-up', dur: 0.45 } }];
    frames.forEach((f, i) => {
      const t0 = 0.5 + i * 0.2;
      layers.push({ type: 'rect', x: f.x, y: 520, w: f.w, h: f.h, r: 20, fill: '$bg2', stroke: '$ink', sw: 8, t0, in: { fx: 'pop', dur: 0.45 } });
      layers.push({ type: 'poly', x: f.x, y: 520, sides: 3, r: 40, rot: 90, fill: ['$accent', '$accent2', '$accent3'][i], t0: t0 + 0.2, in: { fx: 'pop', dur: 0.35 }, loop: { fx: 'pulse', amp: 0.1, period: 1.4 } });
      layers.push({ type: 'text', text: f.label, x: f.x, y: 760, size: 44, font: 'mono', weight: 500, color: '$muted', t0: t0 + 0.15, in: { fx: 'fade', dur: 0.3 } });
    });
    ['#FFD23F', '#FF5630', '#19F5C1', '#E5383B', '#C6F35E'].forEach((c, i) => {
      layers.push({ type: 'circle', x: 720 + i * 120, y: 915, r: 44, fill: c, stroke: '$ink', sw: 6, t0: 1.9 + i * 0.1, in: { fx: 'slide-up', dur: 0.4 }, anim: i === 0 ? [{ t: 3, dur: 0.3, to: { scale: 1.3 }, ease: 'out-back' }] : [] });
    });
    return { w: W, h: H, dur: 4.6, bg: { gradient: ['$bg', '$bg2'], angle: 200, pattern: 'grid', patternOpacity: 0.05 }, layers };
  }

  function sceneExport() {
    return {
      w: W, h: H, dur: 4.4,
      bg: { gradient: ['$bg2', '$bg'], angle: 160, pattern: 'dots', patternOpacity: 0.06 },
      layers: [
        kicker('05 — Export'),
        { type: 'counter', x: 960, y: 410, size: 210, from: 0, to: 100, suffix: ' %', dur: 1.9, ease: 'in-out', t0: 0.3, t1: 2.6, in: { fx: 'fade', dur: 0.3 }, out: { fx: 'slide-up', dur: 0.25 } },
        { type: 'rect', x: 360, y: 610, ax: 0, w: 1200, h: 60, r: 30, fill: '$bg', stroke: '$muted', sw: 4, t0: 0.2, t1: 2.6, in: { fx: 'fade', dur: 0.3 }, out: { fx: 'fade', dur: 0.2 } },
        { type: 'rect', x: 360, y: 610, ax: 0, w: 60, h: 60, r: 30, fill: '$accent', t0: 0.3, t1: 2.6, out: { fx: 'fade', dur: 0.2 }, anim: [{ t: 0.3, dur: 1.9, to: { w: 1200 }, ease: 'in-out' }] },
        { type: 'group', x: 960, y: 470, t0: 2.6, in: { fx: 'pop', dur: 0.5 }, layers: [
          { type: 'rect', x: 0, y: 0, w: 760, h: 190, r: 40, fill: '$ink', shadow: { color: 'rgba(0,0,0,0.35)', blur: 60, y: 24 } },
          { type: 'circle', x: -270, y: 0, r: 56, fill: '$accent2' },
          { type: 'path', d: 'M-26 2 L-8 22 L28 -20', x: -270, y: 0, stroke: '#FFFFFF', sw: 12, fill: 'transparent', t0: 2.9, in: { fx: 'draw', dur: 0.35 } },
          { type: 'text', text: 'ma-video.mp4', x: 60, y: 0, size: 62, font: 'mono', weight: 500, color: '$bg' },
        ] },
        { type: 'text', text: 'Exporté.', x: 960, y: 740, size: 170, color: '$accent', split: 'char', stagger: 0.04, t0: 3, in: { fx: 'pop', dur: 0.4 } },
        { type: 'text', text: 'Rien ne quitte ton navigateur.', x: 960, y: 900, size: 46, font: 'sans', weight: 500, color: '$muted', t0: 3.4, in: { fx: 'fade', dur: 0.5 } },
      ],
    };
  }

  const BLOCKS = [
    { text: 'Tu écris ton script. Bobine le découpe en blocs.', desc: 'Une feuille de script découpée aux ciseaux en trois blocs colorés.', make: sceneScript },
    { text: 'Tu importes ta voix : les silences sautent tout seuls.', desc: 'Une onde sonore dont les silences disparaissent, puis les morceaux se resserrent.', make: sceneVoice },
    { text: 'Pour chaque bloc, tu décris l’animation en une phrase.', desc: 'Un champ de saisie où la phrase se tape toute seule, puis un clic sur Générer.', make: sceneStoryboard },
    { text: 'Bobine en fait une scène animée, calée sur ta voix.', desc: 'Un compteur qui grimpe à 10 000 abonnés, avec des confettis.', make: sceneResult },
    { text: 'Tu ajustes la palette, le format et les sous-titres.', desc: 'Les trois formats de vidéo côte à côte et une rangée de pastilles de couleur.', make: sceneSettings },
    { text: 'Et tu exportes ta vidéo en MP4, sans rien envoyer sur un serveur.', desc: 'Une barre d’export qui se remplit jusqu’à 100 %, puis le fichier MP4 apparaît.', make: sceneExport },
  ];

  /** Projet d'exemple complet, scènes validées par le même filtre que celles de Claude. */
  function project() {
    return {
      id: 'exemple', name: 'Exemple : Bobine en 26 secondes', example: true, format: '16:9', theme: 'minuit', transition: 'cut', captions: false,
      blocks: BLOCKS.map((b, i) => {
        const raw = b.make();
        return { id: 'ex' + i, text: b.text, desc: b.desc, dur: raw.dur, scene: B.Engine.sanitizeScene(raw, W, H, raw.dur), src: 'exemple' };
      }),
    };
  }

  B.Demo = { project };
})(window.Bobine);
