import resources from './locale-resources.json' with { type: 'json' };

function format(pattern, values) {
  return pattern.replace(/\{(\d+)\}/g, (_, index) => {
    const value = values[Number(index)];
    if (value === undefined) throw new Error(`Missing message argument ${index}.`);
    return String(value);
  });
}

function isRecord(value) {
  return value !== null && typeof value === 'object' && !Array.isArray(value);
}

function isPlural(value) {
  return isRecord(value) && Object.hasOwn(value, 'pluralArg');
}

function requireText(message, path) {
  if (typeof message !== 'string' || !message.trim()) {
    throw new Error(`${path} needs nonblank text.`);
  }
}

function patternArguments(pattern, path) {
  requireText(pattern, path);
  if (/[{}]/.test(pattern.replace(/\{\d+\}/g, ''))) {
    throw new Error(`${path} contains an invalid formatting argument.`);
  }
  return [...pattern.matchAll(/\{(\d+)\}/g)].map(([, index]) => Number(index));
}

function requireArguments(actual, expected, path) {
  for (const index of actual) {
    if (!expected.has(index)) throw new Error(`${path} references unknown argument ${index}.`);
  }
  for (const index of expected) {
    if (!actual.has(index)) throw new Error(`${path} requires argument ${index}.`);
  }
}

function referenceArguments(reference, path) {
  if (!isPlural(reference)) return new Set(patternArguments(reference, path));
  const { pluralArg, ...variants } = reference;
  return new Set([pluralArg, ...Object.entries(variants).flatMap(([category, pattern]) =>
    patternArguments(pattern, `${path}.${category}`))]);
}

function compilePlural(message, expected, plurals, path) {
  const { pluralArg, ...variants } = message;
  if (!Object.hasOwn(variants, 'other')) throw new Error(`${path} needs an other plural form.`);
  if (!Number.isSafeInteger(pluralArg) || !expected.has(pluralArg)) {
    throw new Error(`${path} has an invalid plural argument.`);
  }
  const validCategories = plurals.resolvedOptions().pluralCategories;
  for (const [category, pattern] of Object.entries(variants)) {
    const variantPath = `${path}.${category}`;
    if (!validCategories.includes(category)) throw new Error(`${variantPath} is not a plural form.`);
    const argumentsUsed = new Set([pluralArg, ...patternArguments(pattern, variantPath)]);
    requireArguments(argumentsUsed, expected, variantPath);
  }
  return (...values) => {
    if (!Number.isFinite(values[pluralArg])) throw new Error(`${path} needs a numeric plural argument.`);
    return format(variants[plurals.select(values[pluralArg])] ?? variants.other, values);
  };
}

function requireKeys(messages, reference, path) {
  if (!isRecord(messages)) throw new Error(`${path} needs a message group.`);
  for (const key of Object.keys(reference)) {
    if (!Object.hasOwn(messages, key)) throw new Error(`Missing translation ${path}.${key}.`);
  }
  for (const key of Object.keys(messages)) {
    if (!Object.hasOwn(reference, key)) throw new Error(`Unknown translation ${path}.${key}.`);
  }
}

function compileMessages(messages, reference, plurals, prefix) {
  requireKeys(messages, reference, prefix);
  return Object.fromEntries(Object.entries(reference).map(([key, expected]) => {
    const message = messages[key];
    const path = `${prefix}.${key}`;
    if (isRecord(expected) && !isPlural(expected)) {
      return [key, compileMessages(message, expected, plurals, path)];
    }
    const required = referenceArguments(expected, path);
    if (isPlural(message)) return [key, compilePlural(message, required, plurals, path)];
    const used = new Set(patternArguments(message, path));
    requireArguments(used, required, path);
    return [key, used.size ? (...values) => format(message, values) : message];
  }));
}

function localeTag(tag, id) {
  if (typeof tag !== 'string') throw new Error(`${id} needs a valid language tag.`);
  try {
    const [canonical] = Intl.getCanonicalLocales(tag);
    if (canonical && new Intl.Locale(canonical).language) return canonical;
  } catch (invalid) {
    if (!(invalid instanceof RangeError)) throw invalid;
  }
  throw new Error(`${id} needs a valid language tag.`);
}

function compileQuiz(quiz, reference, id) {
  const path = id + '.quiz';
  requireKeys(quiz, reference, path);
  for (const [questionId, question] of Object.entries(quiz)) {
    const questionPath = `${path}.${questionId}`;
    requireKeys(question, { prompt: '', choices: {} }, questionPath);
    requireText(question.prompt, questionPath + '.prompt');
    requireKeys(question.choices, { 0: '', 1: '', 2: '' }, questionPath + '.choices');
    for (const [choiceId, label] of Object.entries(question.choices)) {
      requireText(label, `${questionPath}.choices.${choiceId}`);
    }
  }
  return quiz;
}

export function createLocaleCatalog({ defaultLocale, locales }) {
  if (!isRecord(locales) || typeof defaultLocale !== 'string' || !Object.hasOwn(locales, defaultLocale)) {
    throw new Error('Configure a default River Room locale.');
  }
  const reference = resources.locales.en;
  const tags = new Set();
  const available = Object.entries(locales).map(([id, messages]) => {
    if (!/^[a-z][a-z0-9]*(?:-[a-z0-9]+)*$/.test(id)) {
      throw new Error(`Invalid locale identifier: ${id}.`);
    }
    requireKeys(messages, reference, id);
    const { tag, label, room, lobby, table, quiz } = messages;
    const canonical = localeTag(tag, id);
    if (tags.has(canonical)) throw new Error(`Duplicate language tag: ${tag}.`);
    tags.add(canonical);
    requireText(label, id + '.label');
    const plurals = new Intl.PluralRules(canonical);
    return {
      id, tag: canonical, label,
      room: compileMessages(room, reference.room, plurals, id + '.room'),
      lobby: compileMessages(lobby, reference.lobby, plurals, id + '.lobby'),
      table: compileMessages(table, reference.table, plurals, id + '.table'),
      quiz: compileQuiz(quiz, reference.quiz, id),
    };
  });
  const byId = new Map(available.map(locale => [locale.id, locale]));
  return { available, get: id => byId.get(id) ?? byId.get(defaultLocale) };
}

export const DEFAULT_LOCALE = resources.defaultLocale;
export const localeCatalog = createLocaleCatalog(resources);

export function formatChips(value, lang) {
  return BigInt(value).toLocaleString(localeCatalog.get(lang).tag);
}
