// Local, read-only provenance inventory. No content, source text or credentials are printed.
import { lstatSync, readFileSync } from 'node:fs';
import { resolve, join } from 'node:path';
import { pathToFileURL } from 'node:url';

function requireThat(condition, message) {
  if (!condition) throw new Error(message);
}

function plain(path, directory, optional = false) {
  let stat;
  try { stat = lstatSync(path); } catch (e) {
    if (optional && e.code === 'ENOENT') return false;
    throw new Error('Required local path not available.');
  }
  requireThat(!stat.isSymbolicLink() && (directory ? stat.isDirectory() : stat.isFile()),
    'Expected an ordinary source path (no junction or symlink).');
  return true;
}

// Match the author CSV format: UTF-8 BOM, commas, double quotes, CR/LF,
// multiline values and doubled quotes. Reject malformed fields or rows.
export function parseCsv(input, requiredHeaders) {
  const records = [];
  let row = [], field = '', state = 'start';
  function finishField() { row.push(field); field = ''; state = 'start'; }
  function finishRow() { finishField(); records.push(row); row = []; }
  const text = input.replace(/^\uFEFF/, '');
  for (let i = 0; i < text.length; i++) {
    const ch = text[i];
    if (state === 'quoted') {
      if (ch === '"' && text[i + 1] === '"') { field += '"'; i++; }
      else if (ch === '"') state = 'closed';
      else field += ch;
      continue;
    }
    if (ch === ',') { finishField(); continue; }
    if (ch === '\r' || ch === '\n') {
      if (ch === '\r' && text[i + 1] === '\n') i++;
      finishRow(); continue;
    }
    requireThat(state !== 'closed', 'Malformed CSV after closing quote.');
    if (ch === '"') {
      requireThat(state === 'start', 'Malformed CSV quote.');
      state = 'quoted';
    } else { field += ch; state = 'unquoted'; }
  }
  requireThat(state !== 'quoted', 'Unterminated CSV quoted field.');
  if (row.length || field.length || state === 'closed') finishRow();
  const headers = records.shift() ?? [];
  requireThat(headers.every(h => h.trim()) && new Set(headers).size === headers.length &&
    requiredHeaders.every(h => headers.includes(h)), 'CSV header missing or ambiguous.');
  return records.filter(r => !(r.length === 1 && r[0] === '')).map(r => {
    requireThat(r.length === headers.length, 'CSV row column count mismatch.');
    return Object.fromEntries(headers.map((h, i) => [h, r[i]]));
  });
}

function csv(directory, name, columns) {
  const path = join(directory, name);
  plain(path, false);
  try {
    const text = new TextDecoder('utf-8', { fatal: true }).decode(readFileSync(path));
    return parseCsv(text, columns);
  } catch {
    throw new Error('Malformed or unreadable ' + name + '.');
  }
}

function id(value) {
  const trimmed = String(value ?? '').trim();
  requireThat(/^[1-9][0-9]*$/.test(trimmed), 'Invalid reference ID.');
  return trimmed;
}
function indexed(rows, column) {
  const result = new Map();
  for (const row of rows) {
    const key = id(row[column]);
    requireThat(!result.has(key), 'Duplicate ID in ' + column + '.');
    result.set(key, row);
  }
  return result;
}
function metadata(value) {
  return String(value ?? '').trim().replace(/[\u0000-\u001f\u007f]/g, ' ').slice(0, 200) || '(not specified)';
}

export function inspectOccasion(exportsDirectory, occasionId) {
  const directory = join(exportsDirectory, 'occasion-' + occasionId);
  plain(directory, true);
  const identity = csv(directory, 'Occasion.csv', ['OccN']);
  requireThat(identity.length === 1 && id(identity[0].OccN) === occasionId,
    'Occasion identity mismatch.');

  const names = ['Languages.csv', 'Translations.csv', 'TranslationLinks.csv'];
  const present = names.filter(name => plain(join(directory, name), false, true));
  requireThat(present.length === 0 || present.length === names.length, 'Incomplete translation export.');
  if (!present.length) return { occasionId, status: 'NO_TRANSLATION_EXPORT', groups: [] };

  const languages = indexed(csv(directory, names[0], ['LanguageID', 'LanguageCode']), 'LanguageID');
  const translations = indexed(csv(directory, names[1],
    ['TranslationID', 'LanguageID', 'Translation']), 'TranslationID');
  const links = indexed(csv(directory, names[2],
    ['LinkID', 'TranslationID', 'TextID', 'PetN', 'IsPublished']), 'LinkID');
  const texts = indexed(csv(directory, 'Texts.csv', ['TextID']), 'TextID');
  const phrases = indexed(csv(directory, 'Petgomo.csv', ['PetN']), 'PetN');
  const languageCodes = new Set();
  for (const language of languages.values()) {
    const code = language.LanguageCode.trim();
    requireThat(code && !languageCodes.has(code), 'Missing or duplicate language code.');
    languageCodes.add(code);
  }
  for (const translation of translations.values()) {
    requireThat(languages.has(id(translation.LanguageID)), 'Translation has missing language reference.');
  }
  const groups = new Map(), usedTranslations = new Set(), targetLanguages = new Set();
  for (const link of links.values()) {
    requireThat(link.IsPublished.trim().toLowerCase() === 'true', 'Unpublished translation link in export.');
    const translationId = id(link.TranslationID);
    const translation = translations.get(translationId);
    requireThat(translation, 'Missing linked translation.');
    const textId = link.TextID.trim(), phraseId = link.PetN.trim();
    requireThat(Boolean(textId) !== Boolean(phraseId), 'Ambiguous translation link target.');
    requireThat(textId ? texts.has(id(textId)) : phrases.has(id(phraseId)), 'Missing translation target.');
    const target = (textId ? 'text:' + textId : 'phrase:' + phraseId) + ':' + id(translation.LanguageID);
    requireThat(!targetLanguages.has(target), 'Duplicate published target and language.');
    targetLanguages.add(target);
    const language = languages.get(id(translation.LanguageID)).LanguageCode;
    const fields = [metadata(language), metadata(translation.Translator), metadata(translation.ReviewStatus)];
    const key = JSON.stringify(fields);
    if (!groups.has(key)) groups.set(key, { language: fields[0], translator: fields[1],
      reviewStatus: fields[2], translations: new Set(), links: 0, missingSource: new Set() });
    const group = groups.get(key);
    group.links++;
    group.translations.add(translationId);
    if (!String(translation.Source ?? '').trim()) group.missingSource.add(translationId);
    usedTranslations.add(translationId);
  }
  return {
    occasionId, status: 'RIGHTS_REVIEW_REQUIRED',
    linkedTranslationCount: usedTranslations.size, publishedLinkCount: links.size,
    unlinkedTranslationCount: translations.size - usedTranslations.size,
    groups: [...groups.values()].map(g => ({
      language: g.language, translator: g.translator, reviewStatus: g.reviewStatus,
      translations: g.translations.size, links: g.links, missingSource: g.missingSource.size
    })).sort((a,b) => a.language.localeCompare(b.language) || a.translator.localeCompare(b.translator)
      || a.reviewStatus.localeCompare(b.reviewStatus))
  };
}

function main() {
  requireThat(process.argv.length === 3, 'Usage: node tools/inspect-occasion-translation-publication.mjs SOURCE_ROOT');
  const root = resolve(process.argv[2]), author = join(root, 'author-database'), exportsDirectory = join(author, 'exports');
  for (const p of [root, author, exportsDirectory]) plain(p, true);
  // Inspect both before reporting either, so a partial export cannot look cleared.
  const reports = ['370', '379'].map(id => inspectOccasion(exportsDirectory, id));
  for (const report of reports) console.log(JSON.stringify(report, null, 2));
  console.log('READ ONLY / LINKED TRANSLATION METADATA ONLY / NO RIGHTS CLEARANCE / NO BUILD OR UPLOAD');
}

if (process.argv[1] && pathToFileURL(resolve(process.argv[1])).href === import.meta.url) {
  try { main(); }
  catch (e) {
    // Do not print CSV values, author content or paths in errors.
    console.error('STOP: ' + (e instanceof Error && !e.code ? e.message : 'Local inventory failed.'));
    process.exitCode = 1;
  }
}
