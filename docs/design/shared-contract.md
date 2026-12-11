# Desktop and account contracts

## Desktop command and state contract

The Java child flushes one response per UTF-8 JSON line. Electron pairs replies
with requests in submission order. Java dispatches commands and applies worker
completions on the table owner even while stdin waits for another request.

- `state` returns a public snapshot. Its `sequence` advances once when Java
  builds a fresh snapshot. Several changes before that read share one build.
  If a read occurs between two changes, each published snapshot has its own
  sequence. Cached reads keep the same sequence. Send its `engineId` and
  `sequence` with the next read to receive `unchanged` if both still match.
  A renderer may miss intermediate snapshots. It ignores older sequences from
  the same engine. Reopening a table continues the sequence. Restarting Java
  creates a new engine ID with its own sequence. `openTable` lets a newly
  attached renderer obtain the current open table.
- Mutating play commands identify the observed `handId` and `revision`. Java
  advances the revision once per accepted human or bot action and separately
  on publication of settlement. Rejected and stale actions preserve the turn.
  Status and private-owner changes can advance the snapshot sequence
  independently. The renderer accepts only current snapshots and validates
  private replies against the current engine, hand, request, and visibility.
- Account commands and lobby seats identify a persistent `accountId`. Table seats
  and history events identify a match `playerId`. An authorized actor can issue
  `foldAndShow` to record the fold and disclosure preference together.
  Stale commands return `STALE_COMMAND`. Native focus rejection returns
  `FOCUS_REQUIRED`. Expired account access returns `AUTH_REQUIRED`.
- Java starts bot turns and settlement automatically. `retryBot` and
  `retrySettlement` are explicit intentions accepted in the corresponding
  failed state. `pauseBots` and `resumeBots` refer to the current hand.
  Opening relevant table options permits an active bot job to finish.
  Java waits to launch its successor until the options close. A successful
  next deal clears the previous hand's pause. The next-hand capability requires
  an active seated login, which polling checks without renewing.
- `wagerQuote` uses the observed engine, hand and revision and an exact
  decimal target string. Java returns the additional cost and remaining stack
  as decimal strings. Java revalidates the target when the player acts.
- Public snapshots carry public action and disclosure events. The completed
  history includes the current hand after durable payment is published.
  The renderer can still animate an earlier public prefix after payment.
  Public snapshots omit private card fields. An authorized `reveal` reply
  separates the public `game` snapshot from `cards` and `validForMillis`.
  An authorized `inspect` reply binds its private cards to the observed turn.
  Recovery question and choice identifiers carry no answer key.

## Funded account table API

`SetupSession.startSeatedTable` opens an authenticated roster. Each ready
human chooses a buy-in of at least 400 within the available balance. Between
paid hands, `TableFunds` reports legal funding amounts. The Java controller
authorizes top-ups, recovery and continuation.

`HandCompletion` records account IDs, starting and ending stacks, statistics
and the hand ID. The Java repository loads UTF-8 SQL resources, binds request
values and runs the SQLite transaction. The receipt, balances, lifetime
statistics and chip history commit together. A retry after an ambiguous write
uses the same frozen payment and receipt. Java publishes payment after a
successful save. [SQL resources](../../src/main/resources/sql)

[Game rules](../requirements/game-rules.md) · [Account boundaries](../bva/AccountTable.md) ·
[Storage boundaries](../bva/SqliteProfileRepository.md)
