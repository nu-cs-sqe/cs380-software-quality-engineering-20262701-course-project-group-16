import resources from './locale-resources.json' with { type: 'json' };

function format(pattern, values) {
  return pattern.replace(/\{(\d+)\}/g, (_, index) => String(values[Number(index)]));
}

function messageArguments(message) {
  if (typeof message === 'string') {
    return [...message.matchAll(/\{(\d+)\}/g)].map(([, index]) => Number(index));
  }
  if (message && Object.hasOwn(message, 'pluralArg')) {
    const { pluralArg, ...variants } = message;
    return [pluralArg, ...Object.values(variants).flatMap(messageArguments)];
  }
  return [];
}

function requireKnownArguments(message, defaultMessage, path) {
  const allowed = new Set(messageArguments(defaultMessage));
  for (const index of messageArguments(message)) {
    if (!allowed.has(index)) throw new Error(`${path} references unknown argument ${index}.`);
  }
}

function compileMessages(messages, defaults, pluralRules, prefix) {
  return Object.fromEntries(Object.entries(messages).map(([key, message]) => {
    const path = `${prefix}.${key}`;
    if (typeof message === 'string') {
      requireKnownArguments(message, defaults[key], path);
      return [key, /\{\d+\}/.test(message) ? (...values) => format(message, values) : message];
    }
    if (Object.hasOwn(message, 'pluralArg')) {
      requireKnownArguments(message, defaults[key], path);
      const { pluralArg, other } = message;
      return [key, (...values) => {
        const category = pluralRules.select(values[pluralArg]);
        const pattern = message[category] ?? other;
        return format(pattern, values);
      }];
    }
    return [key, compileMessages(message, defaults[key] ?? {}, pluralRules, path)];
  }));
}

export function createLocaleCatalog({ defaultLocale, locales }) {
  if (!Object.hasOwn(locales, defaultLocale)) {
    throw new Error('Configure a default River Room locale.');
  }
  const defaults = locales[defaultLocale];
  const available = Object.entries(locales).map(([id, { tag, label, room, lobby, table }]) => {
    const plurals = new Intl.PluralRules(tag);
    return {
      id, tag, label, room,
      lobby: compileMessages(lobby, defaults.lobby, plurals, id + '.lobby'),
      table: compileMessages(table, defaults.table, plurals, id + '.table'),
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
