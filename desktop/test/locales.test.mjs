import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import test from 'node:test';
import { matchStatisticText } from '../src/table-copy.mjs';
import resources from '../src/locale-resources.json' with { type: 'json' };
import { createLocaleCatalog, localeCatalog } from '../src/locales.mjs';

test('integration | the configured startup locales expose their native labels and message formats', () => {
  assert.equal(localeCatalog.get().tag, 'en');
  const english = localeCatalog.get('en');
  const chinese = localeCatalog.get('zh');
  assert.equal(english.label, 'English');
  assert.equal(chinese.label, '中文');
  assert.equal(chinese.tag, 'zh-CN');
  assert.equal(english.lobby.readyCount(2, 1), '2 ready · 1 computer');
  assert.equal(english.lobby.readyCount(2, 4), '2 ready · 4 computers');
  assert.equal(chinese.table.card('A', '黑桃'), '黑桃A');
});

test('integration | a locale added through resources joins the selector and formats its own messages', () => {
  const french = {
    ...resources.locales.en,
    tag: 'fr-FR',
    label: 'Français',
    table: { ...resources.locales.en.table, card: '{0} de {1}' },
    quiz: {
      ...resources.locales.en.quiz,
      blinds: {
        prompt: 'Quels sont les montants de la petite et de la grosse blind ?',
        choices: { 0: '5 et 10', 1: '10 et 20', 2: '20 et 40' },
      },
    },
  };
  const catalog = createLocaleCatalog({
    ...resources, locales: { ...resources.locales, fr: french },
  });
  assert.ok(catalog.available.some(locale => locale.id === 'fr' && locale.label === 'Français'));
  assert.equal(catalog.get('fr').tag, 'fr-FR');
  assert.equal(catalog.get('fr').table.card('A', 'pique'), 'A de pique');
  assert.equal(catalog.get('fr').quiz.blinds.choices[1], '10 et 20');
  assert.equal(catalog.get('unknown').id, resources.defaultLocale);
});

test('integration | the English template includes every table validation message for new locales', () => {
  const operations = ['act', 'bot', 'disclose', 'end', 'handoff', 'hide', 'next', 'quit',
    'reveal', 'state', 'switchOwner', 'topup'];
  for (const locale of localeCatalog.available) {
    assert.deepEqual(Object.keys(locale.table.errors ?? {}).sort(), operations);
    assert.ok(operations.every(operation => locale.table.errors[operation].trim().length > 0));
  }
});

test('integration | a translated message cannot reference an argument absent from the default message', () => {
  const german = {
    ...resources.locales.en,
    tag: 'de-DE',
    table: { ...resources.locales.en.table, card: '{0} {2}' },
  };
  assert.throws(() => createLocaleCatalog({
    ...resources, locales: { ...resources.locales, de: german },
  }), /de.*table\.card.*2/);
});

test('integration | configured locales must have complete, nonblank, compatible messages', () => {
  const defects = [
    [catalog => { delete catalog.locales.zh.lobby.quizIntro; }, /zh.*lobby.*quizIntro/],
    [catalog => { catalog.locales.zh.lobby.quizIntro = ' '; }, /zh.*quizIntro/],
    [catalog => { catalog.locales.zh.lobby.quizIntro = []; }, /zh.*quizIntro/],
    [catalog => { catalog.locales.zh.lobby.quizProgress = '{0}'; }, /quizProgress.*1/],
    [catalog => { catalog.locales.zh.lobby.quizProgress = '{0} / {1'; }, /quizProgress/],
    [catalog => { catalog.locales.zh.lobby.extra = 'extra'; }, /zh.*lobby.*extra/],
  ];
  for (const [change, expected] of defects) {
    const catalog = structuredClone(resources);
    change(catalog);
    assert.throws(() => createLocaleCatalog(catalog), expected);
  }
});

test('integration | catalog rejects unknown defaults, invalid identifiers and ambiguous tags', () => {
  const defects = [
    [catalog => { catalog.defaultLocale = 'fr'; }, /default/],
    [catalog => { catalog.locales['Bad ID'] = catalog.locales.zh; }, /identifier/],
    [catalog => { catalog.locales.zh.tag = 'bad_tag'; }, /tag/],
    [catalog => { catalog.locales.zh.tag = 'und'; }, /tag/],
    [catalog => { catalog.locales.zh.tag = 'EN'; }, /tag/],
    [catalog => { catalog.locales.zh.label = ' '; }, /label/],
  ];
  for (const [change, expected] of defects) {
    const catalog = structuredClone(resources);
    change(catalog);
    assert.throws(() => createLocaleCatalog(catalog), expected);
  }
});

test('integration | locales can select different plural categories and reorder arguments', () => {
  const catalog = structuredClone(resources);
  catalog.defaultLocale = 'fr';
  catalog.locales.fr = {
    ...catalog.locales.en,
    tag: 'fr-FR',
    label: 'Français',
    lobby: {
      ...catalog.locales.en.lobby,
      readyCount: {
        pluralArg: 1,
        one: '{1} ordinateur, {0} prêts',
        other: '{1} ordinateurs, {0} prêts',
      },
    },
  };
  const compiled = createLocaleCatalog(catalog);
  assert.equal(compiled.get().id, 'fr');
  assert.equal(compiled.get().lobby.readyCount(2, 0), '0 ordinateur, 2 prêts');
  assert.equal(compiled.get().lobby.readyCount(2, 3), '3 ordinateurs, 2 prêts');
  catalog.locales.zh.lobby.readyCount = { pluralArg: 1, other: '{1} 台电脑 · {0} 就绪' };
  assert.equal(createLocaleCatalog(catalog).get('zh').lobby.readyCount(2, 3), '3 台电脑 · 2 就绪');
  catalog.locales.zh.lobby.readyCount.one = '{0} 台电脑';
  assert.throws(() => createLocaleCatalog(catalog), /readyCount.*one/);
  delete catalog.locales.zh.lobby.readyCount.one;
  delete catalog.locales.zh.lobby.readyCount.other;
  assert.throws(() => createLocaleCatalog(catalog), /readyCount.*other/);
});

test('integration | quiz text preserves every original prompt and choice at its numeric ID', () => {
  // These digests were taken from the original Java bundles in question-ID order.
  const expected = {
    en: '807a2b8121ae137db0e6763ddd02dcd86873acbbcb57375482f3be1268d7d0f9',
    zh: '6dd1d86269ba0844640c7e9725fa3cb897839812bc50f07a993094f3845a9f93',
  };
  const ids = ['allIn', 'blinds', 'board', 'fold', 'private', 'quit', 'refund', 'sidePot', 'tie', 'topUp'];
  for (const [locale, digest] of Object.entries(expected)) {
    const { quiz } = localeCatalog.get(locale);
    assert.deepEqual(Object.keys(quiz).sort(), ids);
    const orderedText = ids.map(id => [id, quiz[id].prompt, ...[0, 1, 2].map(choice => quiz[id].choices[choice])]);
    assert.equal(createHash('sha256').update(JSON.stringify(orderedText)).digest('hex'), digest, locale);
  }
});

test('integration | quiz catalog rejects missing questions and missing, blank or extra choices', () => {
  const defects = [
    quiz => { delete quiz.blinds; },
    quiz => { delete quiz.blinds.choices[1]; },
    quiz => { quiz.blinds.choices[1] = ''; },
    quiz => { quiz.blinds.choices[3] = 'extra'; },
  ];
  for (const change of defects) {
    const catalog = structuredClone(resources);
    change(catalog.locales.zh.quiz);
    assert.throws(() => createLocaleCatalog(catalog), /zh\.quiz\.blinds/);
  }
});

test('integration | match statistics group the completed-hand count at one thousand', () => {
  for (const lang of ['en', 'zh']) {
    assert.equal(matchStatisticText('handsPlayed', 999, lang), '999');
    assert.equal(matchStatisticText('handsPlayed', 1000, lang), '1,000');
  }
});

test('integration | match statistics distinguish percentage points, rates and ratios', () => {
  assert.equal(matchStatisticText('gap', 12.25, 'zh'), '12.3 个百分点');
  assert.equal(matchStatisticText('gap', 12.25, 'en'), '12.3 pp');
  assert.equal(matchStatisticText('pfr', 12.25, 'zh'), '12.3%');
  assert.equal(matchStatisticText('af', 1.2, 'en'), '1.2');
  assert.equal(matchStatisticText('gap', undefined, 'zh'), '—');
});
