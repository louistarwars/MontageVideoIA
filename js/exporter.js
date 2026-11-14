/* Bobine — export vidéo.
   Voie rapide : WebCodecs (encodage image par image, plus vite que le temps réel) vers un MP4.
   Voie de secours : MediaRecorder, en temps réel, pour les navigateurs sans WebCodecs. */
window.Bobine = window.Bobine || {};
(function (B) {
  'use strict';

  const SIZES = {
    '16:9': { 720: [1280, 720], 1080: [1920, 1080], 2160: [3840, 2160] },
    '9:16': { 720: [720, 1280], 1080: [1080, 1920], 2160: [2160, 3840] },
    '1:1': { 720: [720, 720], 1080: [1080, 1080], 2160: [2160, 2160] },
  };
  const BITRATE = { 720: 5e6, 1080: 9e6, 2160: 32e6 };
  const RECORDER_TYPES = ['video/mp4;codecs=avc1.42E01E,mp4a.40.2', 'video/webm;codecs=vp9,opus', 'video/webm;codecs=vp8,opus', 'video/webm'];

  /** Ce que ce navigateur sait faire pour ce format : { mode, video, audio, ext, realtime }. */
  async function probe(W, H, hasAudio, sampleRate) {
    const M = window.BobineMedia;
    if (M && typeof VideoEncoder !== 'undefined') {
      try {
        const video = await M.getFirstEncodableVideoCodec(['avc', 'vp9', 'av1'], { width: W, height: H });
        const audio = hasAudio && typeof AudioEncoder !== 'undefined' ? await M.getFirstEncodableAudioCodec(['aac', 'opus'], { numberOfChannels: 2, sampleRate: sampleRate || 48000 }) : null;
        if (video && (!hasAudio || audio)) return { mode: 'webcodecs', video, audio, ext: 'mp4', realtime: false };
      } catch (e) { /* on tente la voie de secours */ }
    }
    if (window.MediaRecorder && HTMLCanvasElement.prototype.captureStream) {
      const type = RECORDER_TYPES.find((t) => MediaRecorder.isTypeSupported(t));
      if (type) return { mode: 'recorder', type, ext: type.startsWith('video/mp4') ? 'mp4' : 'webm', realtime: true };
    }
    return { mode: 'none' };
  }

  function chunkOf(buffer, from, to) {
    const len = to - from;
    const out = new AudioBuffer({ length: len, numberOfChannels: buffer.numberOfChannels, sampleRate: buffer.sampleRate });
    for (let c = 0; c < buffer.numberOfChannels; c++) out.copyToChannel(buffer.getChannelData(c).subarray(from, to), c);
    return out;
  }
  const breathe = () => new Promise((r) => setTimeout(r, 0));

  /**
   * o : { timeline, duration, W, H, fps, quality, theme, assets, audio (AudioBuffer|null), onProgress(0..1), signal }
   * Retourne { blob, ext, info }.
   */
  async function run(o) {
    await B.Engine.loadFonts();
    const cap = await probe(o.W, o.H, !!o.audio, o.audio && o.audio.sampleRate);
    if (cap.mode === 'none') throw new Error('Ce navigateur ne sait pas encoder de vidéo. Essaie avec Chrome, Edge ou Firefox récents.');
    const canvas = document.createElement('canvas');
    canvas.width = o.W;
    canvas.height = o.H;
    const ctx = canvas.getContext('2d', { alpha: false });
    const opt = { W: o.W, H: o.H, theme: o.theme, assets: o.assets };
    const frames = Math.max(1, Math.round(o.duration * o.fps));
    const aborted = () => o.signal && o.signal.aborted;

    if (cap.mode === 'webcodecs') {
      const M = window.BobineMedia;
      const output = new M.Output({ format: new M.Mp4OutputFormat({ fastStart: 'in-memory' }), target: new M.BufferTarget() });
      const vs = new M.CanvasSource(canvas, { codec: cap.video, bitrate: BITRATE[o.quality] || 9e6, keyFrameInterval: 2 });
      output.addVideoTrack(vs, { frameRate: o.fps });
      let as = null;
      if (o.audio && cap.audio) {
        as = new M.AudioBufferSource({ codec: cap.audio, bitrate: 160000 });
        output.addAudioTrack(as);
      }
      await output.start();
      try {
        const sr = o.audio ? o.audio.sampleRate : 0;
        let audioPos = 0;
        for (let i = 0; i < frames; i++) {
          if (aborted()) throw new DOMException('Export annulé', 'AbortError');
          const t = i / o.fps;
          if (as && audioPos < o.audio.length && audioPos / sr <= t + 0.5) {
            const to = Math.min(o.audio.length, audioPos + sr);
            await as.add(chunkOf(o.audio, audioPos, to));
            audioPos = to;
          }
          B.Engine.renderTimeline(ctx, o.timeline, t, opt);
          await vs.add(t, 1 / o.fps);
          if (i % 6 === 0) {
            o.onProgress && o.onProgress(i / frames);
            await breathe();
          }
        }
        if (as) {
          while (audioPos < o.audio.length) {
            const to = Math.min(o.audio.length, audioPos + sr);
            await as.add(chunkOf(o.audio, audioPos, to));
            audioPos = to;
          }
          as.close();
        }
        vs.close();
        await output.finalize();
      } catch (e) {
        try { await output.cancel(); } catch (e2) {}
        throw e;
      }
      o.onProgress && o.onProgress(1);
      return { blob: new Blob([output.target.buffer], { type: 'video/mp4' }), ext: 'mp4', info: cap };
    }

    /* Voie de secours : on joue la vidéo en temps réel et on l'enregistre. */
    const stream = canvas.captureStream(o.fps);
    let ac = null, src = null;
    if (o.audio) {
      ac = B.AudioKit.audioCtx();
      const dest = ac.createMediaStreamDestination();
      src = ac.createBufferSource();
      src.buffer = o.audio;
      src.connect(dest);
      dest.stream.getAudioTracks().forEach((t) => stream.addTrack(t));
    }
    const rec = new MediaRecorder(stream, { mimeType: cap.type, videoBitsPerSecond: BITRATE[o.quality] || 9e6 });
    const chunks = [];
    rec.ondataavailable = (e) => e.data.size && chunks.push(e.data);
    B.Engine.renderTimeline(ctx, o.timeline, 0, opt);
    const done = new Promise((res) => (rec.onstop = res));
    rec.start(500);
    const t0 = performance.now();
    if (src) src.start();
    await new Promise((res, rej) => {
      const tick = () => {
        const t = (performance.now() - t0) / 1000;
        if (aborted()) return rej(new DOMException('Export annulé', 'AbortError'));
        if (t >= o.duration) return res();
        B.Engine.renderTimeline(ctx, o.timeline, t, opt);
        o.onProgress && o.onProgress(t / o.duration);
        setTimeout(tick, 1000 / o.fps);
      };
      tick();
    }).finally(() => {
      try { src && src.stop(); } catch (e) {}
      if (rec.state !== 'inactive') rec.stop();
      stream.getTracks().forEach((t) => t.stop());
    });
    await done;
    o.onProgress && o.onProgress(1);
    return { blob: new Blob(chunks, { type: cap.type.split(';')[0] }), ext: cap.ext, info: cap };
  }

  B.Exporter = { SIZES, probe, run };
})(window.Bobine);
