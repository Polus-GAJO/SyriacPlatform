import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, mkdirSync, writeFileSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { parseCsv, inspectOccasion } from './inspect-occasion-translation-publication.mjs';

function fixture(t) {
  const root = mkdtempSync(join(tmpdir(), 'occasion-provenance-'));
  t.after(() => rmSync(root, { recursive: true, force: true }));
  const directory = join(root, 'occasion-370');
  mkdirSync(directory);
  const put = (name, content) => writeFileSync(join(directory, name), content);
  put('Occasion.csv', 'OccN\r\n370\r\n');
  put('Languages.csv', 'LanguageID,LanguageCode\n1,en\n2,ar\n');
  put('Translations.csv', 'TranslationID,LanguageID,Translation,Translator,Source,ReviewStatus\n1,1,"synthetic, ""quoted""\nbody",Example Translator,Reference,REVIEWED\n2,2,synthetic,,,\n3,1,unused,Another,Reference,\n');
  put('TranslationLinks.csv', 'LinkID,TranslationID,TextID,PetN,IsPublished\n1,1,10,,true\n2,1,,20,true\n3,2,10,,true\n');
  put('Texts.csv', 'TextID\n10\n');
  put('Petgomo.csv', 'PetN\n20\n');
  return { root, put, directory };
}

test('CSV handles BOM, quoted commas, CRLF, multiline and doubled quotes', () => {
  assert.deepEqual(parseCsv('\uFEFFA,B\r\n"one, two","line\r\n""quoted"""\r\n', ['A','B']),
    [{ A: 'one, two', B: 'line\r\n"quoted"' }]);
  for (const sample of ['A,A\n1,2', 'A,B\n1', 'A,B\n"bad,2', 'A,B\n"x"y,2']) {
    assert.throws(() => parseCsv(sample, ['A','B']));
  }
});

test('linked metadata only, counts unique translations and links, notes missing source', t => {
  const { root } = fixture(t);
  const report = inspectOccasion(root, '370');
  assert.equal(report.linkedTranslationCount, 2);
  assert.equal(report.publishedLinkCount, 3);
  assert.equal(report.unlinkedTranslationCount, 1);
  assert.deepEqual(report.groups, [
    { language: 'ar', translator: '(not specified)', reviewStatus: '(not specified)', translations: 1, links: 1, missingSource: 1 },
    { language: 'en', translator: 'Example Translator', reviewStatus: 'REVIEWED', translations: 1, links: 2, missingSource: 0 }
  ]);
  assert.doesNotMatch(JSON.stringify(report), /quoted|synthetic|body|Reference|Another/);
});

test('older exports without translation tables are separately identified', t => {
  const { root, directory } = fixture(t);
  for (const f of ['Languages.csv','Translations.csv','TranslationLinks.csv']) rmSync(join(directory,f));
  assert.equal(inspectOccasion(root,'370').status, 'NO_TRANSLATION_EXPORT');
});

test('partial export fails closed', t => {
  const { root, directory } = fixture(t);
  rmSync(join(directory,'Languages.csv'));
  assert.throws(() => inspectOccasion(root,'370'), /Incomplete/);
});

test('unpublished, missing or ambiguous references are rejected', t => {
  const { root, put } = fixture(t);
  const header = 'LinkID,TranslationID,TextID,PetN,IsPublished\n';
  for (const v of ['1,1,10,,false','1,99,10,,true','1,1,10,20,true','1,1,99,,true',
    '1,1,10,,true\n2,1,10,,true']) {
    put('TranslationLinks.csv', header + v);
    assert.throws(() => inspectOccasion(root,'370'));
  }
});

test('optional provenance fields are unknown and not deemed cleared', t => {
  const { root, put } = fixture(t);
  put('Translations.csv', 'TranslationID,LanguageID,Translation\n1,1,synthetic\n2,2,synthetic\n');
  const report = inspectOccasion(root,'370');
  assert.equal(report.status, 'RIGHTS_REVIEW_REQUIRED');
  assert.ok(report.groups.every(g => g.translator === '(not specified)' && g.missingSource === 1));
});
