#!/usr/bin/env node
/**
 * Generates client/react/public/sitemap.xml from the MongoDB BSON dump.
 *
 * Usage:
 *   node scripts/generate-sitemap.mjs
 *   make generate-sitemap
 *
 * No external dependencies — pure Node.js.
 */

import { writeFileSync } from 'fs';
import { resolve, dirname } from 'path';
import { fileURLToPath } from 'url';
import { SEED_PATH, readActiveSpellings } from './shared/seedWords.mjs';

const __dirname = dirname(fileURLToPath(import.meta.url));

const SITEMAP_PATH = resolve(__dirname, '../client/react/public/sitemap.xml');
const BASE_URL     = 'https://www.shobdo.info';
const TODAY        = new Date().toISOString().split('T')[0];

// ---------------------------------------------------------------------------
// Sitemap XML builder
// ---------------------------------------------------------------------------

function xmlEscape(s) {
  return s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
}

function buildSitemap(spellings) {
  const homeEntry = [
    '  <url>',
    `    <loc>${BASE_URL}/</loc>`,
    `    <lastmod>${TODAY}</lastmod>`,
    '    <changefreq>weekly</changefreq>',
    '    <priority>1.0</priority>',
    '  </url>',
  ].join('\n');

  const wordEntries = spellings.map(s => {
    const loc = xmlEscape(`${BASE_URL}/bn/word/${encodeURIComponent(s)}`);
    return [
      '  <url>',
      `    <loc>${loc}</loc>`,
      `    <lastmod>${TODAY}</lastmod>`,
      '    <changefreq>monthly</changefreq>',
      '    <priority>0.8</priority>',
      '  </url>',
    ].join('\n');
  });

  const entries = [homeEntry, ...wordEntries].join('\n');
  return [
    '<?xml version="1.0" encoding="UTF-8"?>',
    '<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">',
    entries,
    '</urlset>',
    '',
  ].join('\n');
}

// ---------------------------------------------------------------------------
// Main
// ---------------------------------------------------------------------------

console.log(`Reading ${SEED_PATH} …`);
const spellings = readActiveSpellings();
console.log(`Found ${spellings.length} words (deleted ones left out).`);

const xml = buildSitemap(spellings);
writeFileSync(SITEMAP_PATH, xml, 'utf8');
console.log(`Sitemap written → ${SITEMAP_PATH}  (${spellings.length + 1} URLs)`);
