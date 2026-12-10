# River Room localization

The Electron application offers English and Simplified Chinese before the
first deal. English is the configured startup default. The renderer sets the
document language and uses the selected locale for messages, plural rules,
chip amounts, statistics, and displayed timestamps. Language switching runs
the existing concealment flow. In the lobby it clears the visible account
panel, including any private quiz selections. Reopening the quiz for the same
account can load the same challenge from Java.

## Add another language

1. In [locale-resources.json](../../desktop/src/locale-resources.json), copy a
   configured locale and give the entry a unique identifier, canonicalizable
   BCP 47 language tag, and native-language label.
2. Translate all active keys in `room`, `lobby`, `table`, and `quiz`.
   Keep formatting argument indices and all quiz question and choice IDs.
   Translations can reorder arguments and use plural categories for their
   locale. A plural message needs its `pluralArg` and an `other` form.
3. Run `npm test` and rebuild the desktop application. Verify the new locale
   in the startup selector and in a recovery quiz.

The catalog checks configured identifiers, duplicate language tags, a
configured default, message keys and shapes, nonblank content, placeholders,
and plural forms. The English resource defines the active message schema.
Java sends decimal chip strings and ISO timestamps. The renderer uses
exact integer formatting for chips. The native menu uses platform conventions.

## Recovery protocol

The Java `recovery` command accepts an authenticated account ID and returns
`challengeId` and the questions in engine order. Each question has an `id`
and ordered numeric `choiceIds`. The renderer looks up its prompt and labels
by these identifiers. The `claim` command sends numeric choice IDs in
challenge order. Java owns the question bank, correct answers, scoring,
ownership, eligibility, local-day limits, and SQLite transactions.

Renderer tests cover configured and additional locales, validation boundaries,
and the original English and Chinese prompts and ordered choices. Java
integration tests verify the protocol, answer validation, and exactly-once
reward persistence. The historical
[Java catalog BVA](../bva/Localizations.md) and
[Swing localization BVA](../bva/GamePanelLocalization.md) document the previous
implementation and its checkpoints.
