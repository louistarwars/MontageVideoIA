/* Bobine — sauvegarde locale.
   Le projet en cours (texte, scènes, voix, images) est gardé dans IndexedDB, dans ce navigateur uniquement.
   Tout est facultatif : si le stockage est refusé (navigation privée, aperçu), le studio marche sans. */
window.Bobine = window.Bobine || {};
(function (B) {
  'use strict';
  const DB = 'bobine', STORE = 'projets', KEY = 'courant';
  let dbp = null;

  function open() {
    if (dbp) return dbp;
    dbp = new Promise((res, rej) => {
      let req;
      try {
        req = indexedDB.open(DB, 1);
      } catch (e) {
        return rej(e);
      }
      req.onupgradeneeded = () => req.result.createObjectStore(STORE);
      req.onsuccess = () => res(req.result);
      req.onerror = () => rej(req.error);
      req.onblocked = () => rej(new Error('bloqué'));
    });
    dbp.catch(() => { dbp = null; });
    return dbp;
  }
  function tx(mode, fn) {
    return open().then(
      (db) =>
        new Promise((res, rej) => {
          const t = db.transaction(STORE, mode);
          const r = fn(t.objectStore(STORE));
          t.oncomplete = () => res(r && r.result);
          t.onerror = t.onabort = () => rej(t.error);
        })
    );
  }

  /** Enregistre le projet. Retourne true si la sauvegarde a réussi. */
  async function save(data) {
    try {
      await tx('readwrite', (s) => s.put(data, KEY));
      return true;
    } catch (e) {
      return false;
    }
  }
  async function load() {
    try {
      return (await tx('readonly', (s) => s.get(KEY))) || null;
    } catch (e) {
      return null;
    }
  }
  async function clear() {
    try {
      await tx('readwrite', (s) => s.delete(KEY));
    } catch (e) { /* rien à effacer */ }
  }

  /* Petits réglages (clé API, modèle) : localStorage, toujours sous try/catch. */
  const pref = {
    get(k, def) {
      try {
        const v = localStorage.getItem('bobine:' + k);
        return v == null ? def : v;
      } catch (e) {
        return def;
      }
    },
    set(k, v) {
      try {
        v == null || v === '' ? localStorage.removeItem('bobine:' + k) : localStorage.setItem('bobine:' + k, v);
      } catch (e) { /* stockage indisponible */ }
    },
  };

  B.Store = { save, load, clear, pref };
})(window.Bobine);
