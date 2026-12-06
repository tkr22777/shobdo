#!/usr/bin/env node
/**
 * Generates the sitemap from the seed: client/react/public/sitemap.xml is an index that
 * lists sitemap-1.xml, sitemap-2.xml … each holding at most 45,000 page links (Google's
 * limit is 50,000 per file). Deleted words are left out. Rerun after a seed update.
 *
 * Usage:
 *   node scripts/generate-sitemap.mjs
 *   make generate-sitemap
 *
 * No external dependencies — pure Node.js.
 */

import { readdirSync, unlinkSync, writeFileSync } from 'fs';
import { resolve, dirname } from 'path';
import { fileURLToPath } from 'url';
import { SEED_PATH, readActiveSpellings } from './shared/seedWords.mjs';

const __dirname = dirname(fileURLToPath(import.meta.url));

const PUBLIC_DIR = resolve(__dirname, '../client/react/public');
const BASE_URL = 'https://www.shobdo.info';
const PER_FILE = 45000;
const TODAY = new Date().toISOString().split('T')[0];

function xmlEscape(s) {
  return s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
}

function urlset(locs) {
  return [
    '<?xml version="1.0" encoding="UTF-8"?>',
    '<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">',
    ...locs.map((loc) => `<url><loc>${xmlEscape(loc)}</loc></url>`),
    '</urlset>',
    '',
  ].join('\n');
}

function sitemapIndex(files) {
  return [
    '<?xml version="1.0" encoding="UTF-8"?>',
    '<sitemapindex xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">',
    ...files.map((f) => `<sitemap><loc>${BASE_URL}/${f}</loc><lastmod>${TODAY}</lastmod></sitemap>`),
    '</sitemapindex>',
    '',
  ].join('\n');
}

console.log(`Reading ${SEED_PATH} …`);
const spellings = [...new Set(readActiveSpellings())].sort();
console.log(`Found ${spellings.length} words (deleted ones left out).`);

const locs = [`${BASE_URL}/`, ...spellings.map((s) => `${BASE_URL}/bn/word/${encodeURIComponent(s)}`)];

// Parts from an earlier, longer run would otherwise linger.
for (const f of readdirSync(PUBLIC_DIR)) {
  if (/^sitemap-\d+\.xml$/.test(f)) unlinkSync(resolve(PUBLIC_DIR, f));
}

const files = [];
for (let i = 0; i < locs.length; i += PER_FILE) {
  const name = `sitemap-${files.length + 1}.xml`;
  writeFileSync(resolve(PUBLIC_DIR, name), urlset(locs.slice(i, i + PER_FILE)), 'utf8');
  files.push(name);
}
writeFileSync(resolve(PUBLIC_DIR, 'sitemap.xml'), sitemapIndex(files), 'utf8');
console.log(`Sitemap index → ${PUBLIC_DIR}/sitemap.xml, ${files.length} files, ${locs.length} URLs`);
