/* Bobine — voix : import, enregistrement, repérage des silences, découpe par blocs.
   Tout se fait dans le navigateur avec l'API Web Audio ; le son ne quitte jamais la machine. */
window.Bobine = window.Bobine || {};
(function (B) {
  'use strict';
  const clamp = (v, a, b) => (v < a ? a : v > b ? b : v);
  let ctx = null;

  /** Contexte audio partagé. À appeler depuis un clic : les navigateurs refusent le son sans geste. */
  function audioCtx() {
    if (!ctx) {
      const AC = window.AudioContext || window.webkitAudioContext;
      if (!AC) throw new Error('Ce navigateur ne sait pas lire le son (Web Audio absent).');
      ctx = new AC();
    }
    if (ctx.state === 'suspended') ctx.resume().catch(() => {});
    return ctx;
  }

  async function decode(blob) {
    const data = await blob.arrayBuffer();
    const ac = audioCtx();
    try {
      return await ac.decodeAudioData(data);
    } catch (e) {
      throw new Error('Ce fichier audio est illisible. Essaie un MP3, un WAV ou un M4A.');
    }
  }

  function mono(buffer) {
    const n = buffer.length;
    const out = new Float32Array(n);
    for (let c = 0; c < buffer.numberOfChannels; c++) {
      const d = buffer.getChannelData(c);
      for (let i = 0; i < n; i++) out[i] += d[i];
    }
    if (buffer.numberOfChannels > 1) for (let i = 0; i < n; i++) out[i] /= buffer.numberOfChannels;
    return out;
  }

  /**
   * Repère les passages parlés. sensitivity : 0 (ne coupe que les vrais silences) à 1 (coupe aussi les respirations).
   * Retourne [{ s, e }] en secondes.
   */
  function findSpeech(buffer, sensitivity) {
    const sr = buffer.sampleRate;
    const x = mono(buffer);
    const win = Math.round(sr * 0.02);
    const n = Math.floor(x.length / win);
    if (n < 5) return [{ s: 0, e: buffer.duration }];
    const rms = new Float32Array(n);
    for (let i = 0; i < n; i++) {
      let s = 0;
      for (let j = i * win, end = j + win; j < end; j++) s += x[j] * x[j];
      rms[i] = Math.sqrt(s / win);
    }
    const sorted = Array.from(rms).sort((a, b) => a - b);
    const floor = sorted[Math.floor(n * 0.1)];
    const peak = sorted[Math.floor(n * 0.95)] || 1e-4;
    const k = sensitivity == null ? 0.5 : clamp(sensitivity, 0, 1);
    const thr = Math.max(floor * (2 + k * 3), peak * (0.03 + k * 0.09), 0.002);
    const minGap = Math.round((0.42 - k * 0.2) / 0.02);
    const minLen = 5;
    const segs = [];
    let start = -1, quiet = 0;
    for (let i = 0; i < n; i++) {
      if (rms[i] >= thr) {
        if (start < 0) start = i;
        quiet = 0;
      } else if (start >= 0 && ++quiet >= minGap) {
        if (i - quiet + 1 - start >= minLen) segs.push([start, i - quiet + 1]);
        start = -1;
        quiet = 0;
      }
    }
    if (start >= 0 && n - quiet - start >= minLen) segs.push([start, n - quiet]);
    if (!segs.length) return [{ s: 0, e: buffer.duration }];
    return segs.map(([a, b]) => ({ s: Math.max(0, a * 0.02 - 0.07), e: Math.min(buffer.duration, b * 0.02 + 0.12) }));
  }

  /**
   * Fabrique la voix nettoyée : les passages parlés mis bout à bout, chaque pause ramenée à maxPause au plus.
   * Retourne { buffer, cuts: [{ t, gap }], removed } ; cuts = positions des pauses dans la voix nettoyée
   * (là où l'on peut couper entre deux blocs), gap = durée de la pause d'origine.
   */
  function tighten(buffer, segs, maxPause) {
    const sr = buffer.sampleRate;
    const ch = buffer.numberOfChannels;
    const pieces = [];
    const cuts = [];
    let total = 0;
    segs.forEach((g, i) => {
      if (i > 0) {
        const gap = g.s - segs[i - 1].e;
        const keep = Math.max(0, Math.min(gap, maxPause));
        cuts.push({ t: (total + Math.round((keep * sr) / 2)) / sr, gap: Math.max(gap, 0) });
        pieces.push({ silence: Math.round(keep * sr) });
        total += Math.round(keep * sr);
      }
      const a = Math.round(g.s * sr), b = Math.round(g.e * sr);
      pieces.push({ a, b });
      total += b - a;
    });
    const out = audioCtx().createBuffer(ch, Math.max(1, total), sr);
    const fade = Math.round(sr * 0.008);
    for (let c = 0; c < ch; c++) {
      const src = buffer.getChannelData(c), dst = out.getChannelData(c);
      let pos = 0;
      for (const p of pieces) {
        if (p.silence != null) { pos += p.silence; continue; }
        const len = p.b - p.a;
        dst.set(src.subarray(p.a, p.b), pos);
        const f = Math.min(fade, len >> 1);
        for (let i = 0; i < f; i++) {
          dst[pos + i] *= i / f;
          dst[pos + len - 1 - i] *= i / f;
        }
        pos += len;
      }
    }
    return { buffer: out, cuts, removed: Math.max(0, buffer.duration - out.duration) };
  }

  /**
   * Répartit la voix nettoyée entre les blocs : chaque frontière est posée sur la pause la plus proche
   * de l'endroit attendu (au prorata de la longueur des textes), en préférant les pauses longues.
   * Retourne les n-1 instants de frontière.
   */
  function alignBlocks(cuts, duration, weights) {
    const n = weights.length;
    const sum = weights.reduce((a, b) => a + b, 0) || 1;
    const bounds = [];
    let acc = 0, prev = 0;
    for (let i = 0; i < n - 1; i++) {
      acc += weights[i];
      const ideal = (acc / sum) * duration;
      const span = Math.max(1.2, (weights[i] / sum) * duration * 0.45);
      let best = null, bestScore = Infinity;
      for (const c of cuts) {
        if (c.t <= prev + 0.35 || c.t >= duration - 0.35) continue;
        const d = Math.abs(c.t - ideal);
        if (d > span) continue;
        const score = d - Math.min(c.gap, 1.5) * 0.7;
        if (score < bestScore) { bestScore = score; best = c.t; }
      }
      const t = best != null ? best : clamp(ideal, prev + 0.2, duration - 0.2 * (n - 1 - i));
      bounds.push(t);
      prev = t;
    }
    return bounds;
  }

  /** Crêtes pour dessiner la forme d'onde : n valeurs entre 0 et 1. */
  function peaks(buffer, n) {
    const x = buffer.getChannelData(0);
    const out = new Float32Array(n);
    const step = x.length / n;
    let max = 1e-6;
    for (let i = 0; i < n; i++) {
      let m = 0;
      const a = Math.floor(i * step), b = Math.min(x.length, Math.floor((i + 1) * step) + 1);
      const stride = Math.max(1, Math.floor((b - a) / 64));
      for (let j = a; j < b; j += stride) { const v = Math.abs(x[j]); if (v > m) m = v; }
      out[i] = m;
      if (m > max) max = m;
    }
    for (let i = 0; i < n; i++) out[i] /= max;
    return out;
  }

  function slice(buffer, s, e) {
    const sr = buffer.sampleRate;
    const a = clamp(Math.round(s * sr), 0, buffer.length), b = clamp(Math.round(e * sr), a + 1, buffer.length);
    const out = audioCtx().createBuffer(buffer.numberOfChannels, Math.max(1, b - a), sr);
    for (let c = 0; c < buffer.numberOfChannels; c++) out.getChannelData(c).set(buffer.getChannelData(c).subarray(a, b));
    return out;
  }

  /** Enlève le silence du début et de la fin d'une prise. */
  function trim(buffer) {
    const segs = findSpeech(buffer, 0.4);
    return slice(buffer, segs[0].s, segs[segs.length - 1].e);
  }

  /** WAV PCM 16 bits : format de sauvegarde des voix dans le navigateur. */
  function toWav(buffer) {
    const ch = Math.min(2, buffer.numberOfChannels), sr = buffer.sampleRate, n = buffer.length;
    const data = new DataView(new ArrayBuffer(44 + n * ch * 2));
    const str = (o, s) => { for (let i = 0; i < s.length; i++) data.setUint8(o + i, s.charCodeAt(i)); };
    str(0, 'RIFF'); data.setUint32(4, 36 + n * ch * 2, true); str(8, 'WAVE'); str(12, 'fmt ');
    data.setUint32(16, 16, true); data.setUint16(20, 1, true); data.setUint16(22, ch, true);
    data.setUint32(24, sr, true); data.setUint32(28, sr * ch * 2, true); data.setUint16(32, ch * 2, true); data.setUint16(34, 16, true);
    str(36, 'data'); data.setUint32(40, n * ch * 2, true);
    const chans = [];
    for (let c = 0; c < ch; c++) chans.push(buffer.getChannelData(c));
    let o = 44;
    for (let i = 0; i < n; i++)
      for (let c = 0; c < ch; c++) {
        const v = clamp(chans[c][i], -1, 1);
        data.setInt16(o, v < 0 ? v * 0x8000 : v * 0x7fff, true);
        o += 2;
      }
    return new Blob([data.buffer], { type: 'audio/wav' });
  }

  /**
   * Assemble la bande-son de la vidéo : chaque bloc à sa place, silence là où il n'y a pas de voix.
   * tracks : [{ start, dur, buffer, s, e }] ; retourne un AudioBuffer ou null s'il n'y a aucun son.
   */
  function mixdown(tracks, total) {
    const withAudio = tracks.filter((t) => t.buffer);
    if (!withAudio.length) return null;
    const sr = withAudio[0].buffer.sampleRate;
    const ch = Math.min(2, Math.max(...withAudio.map((t) => t.buffer.numberOfChannels)));
    const out = audioCtx().createBuffer(ch, Math.max(1, Math.ceil(total * sr)), sr);
    for (const t of withAudio) {
      const a = Math.round(t.s * t.buffer.sampleRate);
      const len = Math.min(Math.round((t.e - t.s) * t.buffer.sampleRate), Math.round(t.dur * sr));
      const at = Math.round(t.start * sr);
      for (let c = 0; c < ch; c++) {
        const src = t.buffer.getChannelData(Math.min(c, t.buffer.numberOfChannels - 1));
        const dst = out.getChannelData(c);
        const n = Math.min(len, src.length - a, dst.length - at);
        if (n > 0) dst.set(src.subarray(a, a + n), at);
      }
    }
    return out;
  }

  /** Le micro n'existe que sur une page servie en HTTPS, hors de la visionneuse Claude. */
  function canRecord() {
    return !window.claude && !!(navigator.mediaDevices && navigator.mediaDevices.getUserMedia && window.MediaRecorder);
  }

  /** Démarre un enregistrement micro. Retourne { stop(): Promise<Blob>, cancel(), level(): 0..1 }. */
  async function record() {
    let stream;
    try {
      stream = await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: true, noiseSuppression: true } });
    } catch (e) {
      throw new Error('Micro indisponible : autorise-le dans le navigateur, ou importe un fichier audio.');
    }
    const ac = audioCtx();
    const srcNode = ac.createMediaStreamSource(stream);
    const an = ac.createAnalyser();
    an.fftSize = 512;
    srcNode.connect(an);
    const buf = new Float32Array(an.fftSize);
    const rec = new MediaRecorder(stream);
    const chunks = [];
    rec.ondataavailable = (e) => e.data.size && chunks.push(e.data);
    rec.start(250);
    const close = () => { stream.getTracks().forEach((t) => t.stop()); try { srcNode.disconnect(); } catch (e) {} };
    return {
      level() {
        an.getFloatTimeDomainData(buf);
        let m = 0;
        for (let i = 0; i < buf.length; i++) m = Math.max(m, Math.abs(buf[i]));
        return Math.min(1, m * 1.6);
      },
      stop() {
        return new Promise((res) => {
          rec.onstop = () => { close(); res(new Blob(chunks, { type: rec.mimeType || 'audio/webm' })); };
          rec.state !== 'inactive' ? rec.stop() : rec.onstop();
        });
      },
      cancel() { try { rec.state !== 'inactive' && rec.stop(); } catch (e) {} close(); },
    };
  }

  B.AudioKit = { audioCtx, decode, findSpeech, tighten, alignBlocks, peaks, slice, trim, toWav, mixdown, canRecord, record };
})(window.Bobine);
