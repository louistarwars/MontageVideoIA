#!/usr/bin/env node
/* Fabrique la version « un seul fichier » de Bobine, pour la publier comme artifact Claude.
   Usage : node tools/build-artifact.mjs [sortie.html]
   La page publiée n'a ni <html>, ni <head>, ni <body> (la visionneuse les ajoute) :
   on garde le titre, les polices, puis on incorpore la feuille de style et les scripts.
   Le SDK Anthropic n'est pas embarqué : dans la visionneuse, Bobine passe par le compte Claude de la personne. */
import { readFileSync, writeFileSync, mkdirSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const out = resolve(process.argv[2] || join(root, 'dist', 'bobine-artifact.html'));
const read = (p) => readFileSync(join(root, p), 'utf8');

const html = read('index.html');
const title = html.match(/<title>[\s\S]*?<\/title>/)[0];
const fonts = html.match(/<link rel="stylesheet" href="https:\/\/fonts\.googleapis\.com[^>]*>/)[0];
let body = html.slice(html.indexOf('<body>') + 6, html.lastIndexOf('</body>'));

body = body.replace(/<script src="([^"]+)"><\/script>/g, (_, src) => `<script>\n${read(src).replace(/<\/script/gi, '<\\/script')}\n</script>`);

const page = [
  title,
  '<meta name="claude:viewport-fit-sides" content="cover">',
  fonts,
  `<style>\n${read('css/bobine.css')}\n</style>`,
  body.trim(),
  '',
].join('\n');

mkdirSync(dirname(out), { recursive: true });
writeFileSync(out, page);
console.log(`${out} — ${(Buffer.byteLength(page) / 1024).toFixed(0)} Ko`);
