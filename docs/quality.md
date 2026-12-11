# Quality checks

Run `bash ./gradlew --no-daemon build pitest` for Java and `npm test` in
`desktop` for the renderer and Electron bridge. Run `npm run test:desktop`
against the prepared engine and renderer to exercise real desktop windows.

| Check | Scope |
| --- | --- |
| JUnit | Java rules, account storage, application services and desktop controller |
| Checkstyle and SpotBugs | Java production and test code. The additional seat-rule check covers named game constants. |
| JaCoCo | The named cyclomatic coverage inventory in the [Gradle build](../build.gradle.kts). The launcher remains exempt. |
| PIT | All six Java production packages, including the launcher, views, enums and nested types. See [launcher verification](#launcher-and-mutation-scope). |
| Desktop tests | React view and IPC tests, plus Electron scenarios for login, privacy, gameplay and recovery |
| Java 11 startup | The [engine smoke test](../.github/scripts/smoke_engine.py) verifies registration, SQLite restart, login and a funded lobby. |

## Grading rubric evidence

### Product quality

| Criterion | Evidence and remaining limits |
| --- | --- |
| Early coverage and mutation analysis | The November 3 quality configuration introduced scoped JaCoCo and PIT in Week 6. The weekly report preserves the early measurements and their original scope. [Configuration commit](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/commit/7e65692f8acb8ab3d6007b5b6415850a713944ba) · [Week 6](weekly-reports.md#week-6) |
| Cyclomatic complexity | The final local run covers 2,707/2,710 raw counters and 2,707/2,707 handwritten counters in the required scope. The three generated SQLite paths remain visible in the raw figures. Instructor acceptance of this documented adjustment has not been confirmed. [Final counters](#december-11-comprehensive-candidate-verification) · [Bytecode analysis](#sqlite-coverage-and-java-11-resource-cleanup) |
| Non-equivalent mutants | The final local XML records 3,255/3,274 ordinary kills. Nineteen individually explained equivalents give 3,255/3,255 adjusted, with zero unresolved records. [Full-project mutation result](#full-project-mutation-result) |
| Boundary value analysis | The [BVA index](bva/README.md) maps all 114 top-level Java classes and 10 interfaces to exercised boundaries or to its implementation. [Component cases](bva/component-boundaries.md) also cover desktop behavior. Index coverage counts types, while each row identifies what its assertions actually exercise. |
| All tests pass | The [December 11 candidate verification](#december-11-comprehensive-candidate-verification) records local results. For coverage commit `37e0883`, all six jobs passed across the push and pull request runs. See the [weekly results](weekly-reports.md#december-11-coverage-verification) for that earlier CI evidence. |
| TDD and BDD | The [chronology](tdd/README.md) links historical RED and GREEN commits, observed local failures, and executable Given/When/Then scenarios. Earlier test-first ordering and stakeholder approval are only established where a dated record exists. |
| Test quality | Unit cases isolate the decision being asserted. Database, engine, process and window collaborations have named integration boundaries. See [test scope](#test-scope) and the coverage and mutation counts in the weekly results. |
| Required features | [Game rules](requirements/game-rules.md) and [player statistics](requirements/player-statistics.md) define acceptance. [Funded lifecycle](../src/test/java/application/FundedLifecycleIntegrationTest.java) checks settlement and continuation. [Desktop bridge tests](../src/test/java/desktop/DesktopBridgeIntegrationTest.java) and [window scenarios](../desktop/e2e/room.test.mjs) cover accounts, recovery, privacy, play and replay. |
| Integration on main features | The funded lifecycle exercises dealing through settlement and retry. The desktop account and recovery suite exercises authentication, privacy and persistence through the command boundary. [Funded lifecycle](../src/test/java/application/FundedLifecycleIntegrationTest.java) · [Desktop integration](../src/test/java/desktop/DesktopBridgeIntegrationTest.java) · [SQLite integration](../src/test/java/persistence/SqliteHandSettlementTest.java) |
| Team coding standard | [Project conventions](../AGENTS.md), [Checkstyle](../config/checkstyle) and [SpotBugs exceptions](../config/spotbugs/exclude.xml) document the checks that run in the build. |
| Internationalization | [Locale design](design/localization.md), the [locale tests](../desktop/test/locales.test.mjs) and the bilingual window scenarios cover text, formatting and player-facing actions. The match statistics tests exercise thousands grouping and percentage-point labels in both languages. |
| Clean Code | Instructor feedback guides responsibilities, parameter meaning and conditional logic. The application refactor groups funding and showdown claims with their operations. The Week 11 checkpoint records the development and review work. Final instructor sign-off is pending confirmation. [Instructor feedback](instructor-code-review.md) · [Week 11](weekly-reports.md#week-11) |

### Process quality

| Criterion | Evidence and remaining limits |
| --- | --- |
| Continuous integration | The Week 5 workflow was added on November 1 after the October 29 initial commit. The current workflow checks Java, the installed Java 11 engine, PIT, React and Electron. [First CI commit](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/commit/de3345ef05032d4fd69f1172f4e4410c326d6913) · [Current workflow](../.github/workflows/ci.yml) |
| Board usage and detailed tasks | The recorded December 11 board view showed nine tracked items Done. Issue descriptions cover acceptance criteria, assigned work and verification. The board's current status and the completeness of its past activity are distinct from issue closure. [Board](https://github.com/orgs/nu-cs-sqe/projects/128/views/1) · [Setup issue](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/issues/1) · [Week 8 issue](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/issues/28) · [Week 9 issue](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/issues/35) |
| Weekly planning and evaluation | Weeks 5–11 record plans where available, assigned work, checkpoints, progress assessments and unfinished items. [Weekly reports](weekly-reports.md) |
| Contributions and review | Kevin's domain and application work, Estella's integration, and Kevin's coverage work are linked in the final weekly entry. The final PR still requires human review by both contributors. [Week 11](weekly-reports.md#week-11) · [Final PR #49](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/pull/49) |
| Instructor feedback and follow-up | The original comments remain in the repository. The later review records the changes and the verification following that feedback. [Instructor comments](instructor-code-review.md) · [Week 7 follow-up](weekly-reports.md#instructor-follow-up-and-integration--november-15) · [Review adjustments](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/pull/24) |
| Branch protection | GitHub reports `main` and `feedback` as protected. The setup issue requests required approval and CI. Enforcement of those two merge requirements remains unverified. [Setup issue](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/issues/5) |

### Feature acceptance

| Player-visible feature | Executable evidence |
| --- | --- |
| Local accounts, 400-chip minimum buy-in, six-seat readiness and recovery | [Account and lobby scenarios](../src/test/java/desktop/DesktopBridgeIntegrationTest.java), [buy-in limits](../src/test/java/application/BuyInLimitsTest.java), [reward and restart windows](../desktop/e2e/room.test.mjs) |
| Deal, blinds, legal wagers, short all-ins and departures | [Deal setup](../src/test/java/integration/GameInitializerIntegrationTest.java), [short all-ins](../src/test/java/domain/model/ShortAllInBettingTest.java), [departure and live call cost](../src/test/java/domain/model/DepartureBettingTest.java) |
| Bot play and learning | [Played hands](../src/test/java/application/BotPlayedIntegrationTest.java), [exact river decisions](../src/test/java/application/BotRiverIntegrationTest.java), [opponent observations](../src/test/java/bot/learning/OpponentLearningIntegrationTest.java) |
| Hold'em ranking, pots, ties, refunds and once-only account credit | [Showdown resolution](../src/test/java/domain/model/ShowdownResolverTest.java), [pot settlement](../src/test/java/domain/model/PotSettlementTest.java), [funded lifecycle](../src/test/java/application/FundedLifecycleIntegrationTest.java) |
| Shared-seat privacy, replay and both display languages | [Hand review](../src/test/java/application/ReviewedHandTest.java), [replay](../desktop/test/hand-history.test.mjs), [desktop walkthroughs](../desktop/e2e/room.test.mjs) |
| Match and lifetime statistics | [Metric definitions](requirements/player-statistics.md), [completed-hand statistics](../src/test/java/application/CompletedStatisticsIntegrationTest.java), [storage and rollups](../src/test/java/persistence/LifetimeStorageTest.java) |

## Test scope

Run `bash ./gradlew unitTest` for single-class or single-behavior Java tests and
`bash ./gradlew integrationTest` for collaborations. Each JUnit method inherits one
scope tag from its class or declares one in a mixed suite. The ordinary `test` and
`build` tasks discover both scopes. Parameterized rows inherit their method's scope.

| Suite | Intended boundary |
| --- | --- |
| Java unit | Construct input values directly. Control clocks, random draws, schedulers and repository responses where a collaborator would determine the result. |
| Java integration | Name the real interaction under test, such as deal → game state, policy → legal action, or repository → SQLite. Fault-injecting JDBC proxies still exercise a real database. Desktop controller scenarios use real SQLite and a test-only low-cost password derivation. Credential restart, cryptography, Java smoke and Electron walkthroughs exercise production derivation. |
| Node | `npm test` lists each case as unit or integration. Renderer calculations take in-memory inputs. Locale contracts load the shipped JSON. Pipe and close-order cases launch a controlled child process. |
| Electron end to end | `npm run test:desktop` exercises real windows, IPC, the prepared Java engine and isolated temporary account data. |
| Java smoke | A separate installed process restarts against one temporary SQLite directory and reads back the account created before restart. |

Use [the boundary tables](bva/README.md) to locate the input partition, expected
result and test method. For example, wager validation covers both inclusive limits
and their immediate neighbors above JavaScript's safe integer range. Recovery and
privacy tests use state transitions such as a claim before/after its deadline or a
reveal before/after losing focus. [The Week 6 TDD record](tdd/README.md#played-session-run-of-november-5)
records contemporaneous failing and passing runs. Later regression or mutation
tests retain their original provenance.

Gradle writes the reports to `build/reports`. The [CI workflow](../.github/workflows/ci.yml)
uploads Java reports. [SpotBugs filters](../config/spotbugs/exclude.xml) identify
reviewed exceptions. The [instructor feedback](instructor-code-review.md) and
[BVA index](bva/README.md) document code conventions and test boundaries.

See the [weekly report](weekly-reports.md#week-11) for the latest verified results.
The [archived verification record](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/blob/8284ebeb6428b3f84c577bb6afa1ef72ba28323e/docs/quality.md) retains earlier TDD checkpoints,
mutation survivors, coverage scopes and reviewed exceptions at their original revision.

### SQLite coverage and Java 11 resource cleanup

At the PR #46 baseline (`37e0883`, same Java sources as `b0a5fbb`),
the persistence package had 463/463 lines, 121/124 branch outcomes and 148/151
complexity counters. No handwritten persistence condition had a missed outcome.
The three missed complexity counters map to closing braces. Java 11
`javap -c -l -p` identifies the instructions at those lines:

| Java method and baseline line | Retained bytecode check | Handwritten decision exercised |
| --- | --- | --- |
| `SqliteChipLedger.recordHand:56` | Offset 80, skip `PreparedStatement.close()` if the insert statement is null on early success | At line 53 both first insert and duplicate insert ran. Matching and conflicting receipt checks also took both outcomes. |
| `SqliteRecoveryLedger.wasClaimed:51` | Offset 44, skip `ResultSet.close()` if the result set is null on early return | At line 44 both missing and existing challenges ran. |
| `SqliteRecoveryLedger.wasClaimed:52` | Offset 55, skip `PreparedStatement.close()` if the query is null on early return | At line 47 both the original owner and a different claimant ran. |

The insert statement has already executed, and the recovery query and cursor
have already returned successfully, before these branches run. Their null paths
are unreachable. JaCoCo 0.8.15's [javac 11 resource filter](https://github.com/jacoco/jacoco/blob/v0.8.15/org.jacoco.core/src/org/jacoco/core/internal/analysis/filter/TryWithResourcesJavac11Filter.java)
recognizes the exception handler and the adjacent normal close sequence. It
does not match every copy of a normal close emitted for multiple return paths.
Running the installed 0.8.15 filter set against these compiled methods
confirmed that offsets 80, 44 and 55 are retained. The corresponding later
normal-close checks (95, 96 and 107) and the exception-handler close checks
were filtered. Both the XML and HTML report one covered and one missed
outcome on each listed line.

Removing **both outcomes** of each generated decision from a separate calculation
gives persistence 118/118 handwritten branch outcomes and 148/148 complexity.
The whole PR #46 report was 2,241/2,248 branches and 2,711/2,718 complexity
raw, or 2,238/2,242 and 2,711/2,715 after this adjustment alone. Line coverage
is unaffected. Gradle, the ledgers and their SQL resources keep their original
measurement and transaction behavior.

`SqliteHandSettlementTest` verifies a first payment, an identical retry, a
conflicting receipt, balances, lifetime statistics and history after rollback,
and exactly one payment after retry. Its recovery cases cover a new claim,
an existing claimant and a foreign claimant. These assertions are independent
of how javac closes a JDBC resource.

### Handwritten coverage and scope audit

The local coverage checkpoint passed 1,737 tests (827 unit and 910 integration;
zero failures, errors or skips). The three Checkstyle reports and both SpotBugs
reports contain zero findings. All 39 desktop unit tests passed locally.

| Unchanged Gradle inventory | Lines | Branch outcomes | Complexity |
| --- | ---: | ---: | ---: |
| PR #46 XML | 6,249/6,252 | 2,241/2,248 | 2,711/2,718 |
| Local XML | 6,237/6,237 | 2,235/2,238 | 2,708/2,711 |
| Local, excluding only the three verified javac decisions | 6,237/6,237 | 2,232/2,232 | 2,708/2,708 |

The smaller denominators reflect removed duplicate lookup and decision paths.
No Gradle classes, mutators, tests or thresholds were removed.

Four other missed complexity counters at `37e0883` came from the following
source decisions. The funding and history regressions already exercise their
supported boundaries.

| Baseline location | Reason and disposition |
| --- | --- |
| `DesktopSnapshot.needsFunding:69` | Opening binds **every** human to a distinct authenticated account. The funds projection emits a row for every bound player, including zero-stack and stopped seats. Departure replacements are bots. The lookup now uses the bound account directly. |
| `DesktopSnapshot.presets:199` | For a pot after calling of at least four, the half-, three-quarter- and full-pot integer targets strictly increase. For pots of zero through three, the only repeated increments are zero or one. A full raise requires at least the big blind (at least two); the sole legal short target is the all-in amount, already emitted separately. Removing the previous-target cache preserves order, rounding and unique legal targets. |
| `HandHistory.positionLabels:49` | A review starts at the deal. `SeatOrder.positionsFor` requires at least two dealt players, including short blinds that became all-in. Heads-up through six-seat opening positions remain covered. |
| `EquityRequest.findViewer:164–169` | `GameState.viewFor` requires an existing seat before it creates a projection. That same immutable, already privacy-filtered seat is now available directly on `GameView`. Equity and policy requests no longer search for an owner the view already has. Concealed and revealed projections are checked separately. |

The JaCoCo inventory names 116 of 140 top-level Java source types.
Nine omitted interfaces have no executable methods. The default history method
on `ProfileRepository` is included. Twelve omitted enums are simple constants
apart from `BotPersonality`'s tuning values. The one explicit nested exclusion
is the plain enum `ShowdownResult.Status`; measured parents include their other
nested implementations. The remaining omissions are `DesktopMain`, `GameView`
and `PlayerView`. The latter two provide privacy-filtered input to the Java bot
as well as to presentation, so the View exemption alone is an incomplete
description of their responsibility.

A separate JaCoCo analysis of the **same full test execution data** found
18/18 complexity for `GameView`, 13/13 for `PlayerView`, and 5/5 for
`BotPersonality`. Separate PIT runs killed 16/16, 10/10, and 3/3 respectively.
These results are additional to the Gradle XML. For the exempt entry class,
the same JaCoCo data shows 6/9 complexity. Before the lifecycle tests, supplemental PIT produced 7 kills
and 7 uncovered launcher/shutdown mutations. The protocol regression observes
both replies before closing the output writer and kills removal of its flush.
The installed-process smoke test uses a different JVM and supplies no in-process
PIT coverage for `main`.

### Showdown mutation timeouts

A focused PIT run **before the queue change** on `ShowdownClaims` with
`ReviewedHandTest` produced 26
ordinary kills and three timeouts in 29 mutants. None of its baseline tests
took two seconds. The three altered programs have a concrete nontermination
path on a valid river:

| Baseline line | Removed call | Consequence |
| --- | --- | --- |
| 91 | `resolveBotClaim(id)` | A pending bot stays at the head, so the next loop iteration selects the same bot. |
| 97 | `tableNext()` | A bot entitled or required to show never leaves the queue. No cards are tabled. |
| 99 | `muckNext()` | A losing bot facing a shown hand never withdraws its claim or leaves the queue. |

The PR #46 records retain their original `TIMED_OUT` status. An experimental
JUnit timeout detected all three loops but the targeted run also recorded two
`RUN_ERROR` results. The committed baseline and the current tests use normal
synchronous assertions without a timeout thread.

The queue now advances once per successful bot decision. It keeps the claimant
at the head while comparing cards and publishing disclosure. The public history
records the event before visibility changes. A human at the head still pauses
progression, and the last unopposed claimant retains the pot without being
forced to reveal. Two real funded-river scenarios check the exact event sequence
and payouts for winning, tied, losing and forced-show bots.

With the same default mutation operators and timeout settings, focused PIT on
the revised classes killed **30/30** in `ShowdownClaims`, **56/56** in
`ReviewCards` and **5/5** in `ReviewCards.Holding`. The show, muck and
whole-decision call removals all failed ordinary tests. No mutant timed out,
lacked coverage or had a run error. These are class-level results. The full
JaCoCo checkpoint above predates these changes.

### Desktop privacy and settlement mutation results

The bridge constructs one real `SetupSession` for its table. The private-reply
regression starts with a different dealt human selected. It compares the reply
against the acting player's actual pair and reads the Java session immediately
on return. This distinguishes wrong-viewer and missing-concealment behavior
even though public JSON omits private cards in both cases.

A targeted run before removing the opening-side history clear produced
**174 killed, 7 survived** out of 181 in `DesktopTable`,
with zero uncovered mutants, timeouts or run errors. PIT identifies the private
reply test as the killer for removals of `selectViewer`, `revealCards` and
`hideCards`. The blocked-payment test kills removal of the invalidation on
entry to saving and the invalidation on transition to blocked. It observes a
pending snapshot during explicit retry, then polls with that same sequence.

| Surviving change before history cleanup | Effect under the funded desktop contract |
| --- | --- |
| Omit `closeTable`'s history clear | A closed table retains the old list in memory. Reading its history requires an open table, and starting one currently clears it again. Earlier release is a real resource-lifetime difference. |
| Omit `start`'s history clear | The list is empty on construction and after every successful close. Starting an open table is rejected before this operation. |
| Omit `closeTable`'s snapshot invalidation | Cancellation also invalidates the cache. Reopening can expose a different numeric sequence. |
| Omit `start`'s snapshot invalidation | Resuming bot coordination invalidates the cache before returning the new snapshot. Its numeric sequence can differ. |
| Ignore the solo early return in `expectedHuman` | On a solo table the only human that can be returned is the sole account. Filtering the current owner against that same account preserves both ownership and absence. |
| Initially select an account on a shared table in `seatAccounts` | `beginHand` clears the shared owner before the first snapshot, bot callback or private operation. |
| Omit `start`'s final eligibility check | Opening a funded six-seat table leaves live betting decisions. If a scheduler completes a bot action synchronously, accepted actions already check settlement eligibility. |

The [snapshot contract](design/shared-contract.md) uses sequences for freshness
and ordering. It does not specify an exact increment per lifecycle operation.
The two sequence changes have an observable numeric difference. They are
excluded from any claim of strict equivalence. The focused counts retain all
seven raw survivors.

### Completed-hand replay lifetime

Each new `DesktopTable` starts with an empty archive. Dealing the next hand
archives the previous public replay only after `SetupSession.nextHand()`
succeeds. While a table is open, a history read returns those entries plus the
current hand if payment has been published. Rejecting a second open, declining
an early close, queuing a payment and retrying a failed save all preserve the
archive. A replacement player enters the same table and can see the same public
history.

`closeTable` releases the archive after the Java session accepts the close.
It is the only transition that lets the same desktop object open a different
table. The repeated `end` command retains its closed-table error. The Java
model still holds its last paid state for stopped-table account queries.
Desktop replay access requires an open table, and a successful new deal
installs a new current hand. Engine shutdown has a separate lifetime. A
restarted bridge creates its own table and authenticates accounts again against
the same SQLite ledger.

All 17 focused desktop lifecycle cases passed before and after removing the
opening clear. Separate Java child-process runs with six funded accounts,
two folded-out hands and a close/reopen gave the following values in both
versions. The comparison checks this implementation change without imposing
exact sequence increments on future implementations.

| Protocol checkpoint | Revision | Snapshot sequence |
| --- | ---: | ---: |
| First opening | 1 | 2 |
| First payment published | 7 | 24 |
| Second hand dealt | 8 | 28 |
| Second payment published | 14 | 50 |
| Reopened after close and a rejected repeated close | 15 | 55 |

After the history cleanup, the same targeted PIT run on `DesktopTable` produced
**175/180 killed**, five survivors, and zero uncovered mutants, timeouts or run
errors. The opening-side mutation site disappeared. Removing the sole remaining
clear on close is now killed by
`completedHandsSeparateReservedFundsFromChipBalancesAndResetUponReopen`: an
archived hand becomes visible on the newly opened table. The five remaining
records are the two snapshot invalidations, the solo early return, the initial
shared owner and the opening settlement check described above.

### Public snapshot generations and action revisions

The Java owner now assigns a sequence when it successfully builds a public
snapshot. Repeated invalidations before that build can discard the same cache.
Java compares both fields of the poll cursor, Electron forwards the response
in request order, and the renderer checks engine identity and sequence order.
Native focus checks and private request tickets use separate authorization
checks. The [wire contract](design/shared-contract.md) documents these roles.

| Survivor from the five-record checkpoint | Disposition on the current source |
| --- | --- |
| Delete `start` cache invalidation | Removed the duplicate operation. The first opening has an empty cache, and close releases the preceding table's cache. Under the earlier protocol this deletion changed the published number. |
| Delete `closeTable` cache invalidation | Equivalent for the supported desktop protocol. A rejected close fails in `requireCurrent` or `session.endTable` before either version reaches the cache. A successful close clears history and owner and marks the table closed. On the running engine, `bots.cancel()` invokes the same cache invalidator on the owner thread before another command runs. Clearing the cache assigns no sequence. Both versions reject state/history reads while closed, return an empty `openTable`, and build a fresh projection on reopen. Engine shutdown stops accepting requests; a restart creates a new cache and engine ID. The production close method keeps explicit ownership of releasing its projection. |
| Skip the solo early return in `expectedHuman` | Equivalent for the supported desktop protocol. The shared path is identical. On a solo table, peeking at the disclosure queue or reading the actor from the open hand's six validated seats yields either no bound human or the sole account. `lockPreviousOwnerOnHandoff` can only filter the existing owner by that same ID. It cannot grant access or remove a different owner. These lookups neither change the handoff nor consult the login clock, reveal cards, dequeue a claimant, or generate a public snapshot. At the same clock inputs, authorization, expiry errors, revisions and sequences are identical. Keeping the guard saves the extra work. |
| Initialize a shared owner in `seatAccounts` | Removed the transient assignment. Each hand initializes its owner once. A shared opening is locked and a solo opening selects its one bound account. |
| Delete `start`'s opening settlement check | Removed the duplicate check. Six funded seats are dealt in and at most the two blinds can be all-in before the first action. Accepted bot actions still check eligibility, including synchronous completions. |

A real Java child with SQLite played two hands, closed the table and reopened
it. At the five checkpoints in the preceding table, revisions stayed
`1, 7, 8, 14, 15`. Sequences changed from `2, 24, 28, 50, 55` to
`1, 12, 13, 24, 25`. These are observed traces. The regressions assert
relative ordering, cursor equality, and the single increment between adjacent
generated snapshots. They also cover an accepted call, an illegal check,
a stale replay, asynchronous bot completion, an intervening read during
settlement retry, and a restarted engine receiving an old cursor.

The four-target PIT run killed **399/407**: `DesktopTable` **175/177**,
`DesktopSnapshot` **78/79**, `BettingDecision` **70/75**, and
`PokerHandEvaluator` including its nested search **76/76**. The independent
seven-target run on `GameState`, `BettingRound`, `AcceptedAction`,
`FundingCapacity`, `BotPolicy`, `PolicyRequest` and `CallValue` killed
**381/389**. All remaining records in both runs were ordinary survivors;
neither run had an uncovered mutant, timeout or run error. Five focused
JUnit classes passed **140** cases and the renderer state and Electron engine
tests passed **16** cases.

### Other PR #46 mutation records

The baseline XML contains 3,202 ordinary kills, 37 survivors, three timeouts
and one uncovered mutant (3,243 total). The single uncovered mutation returns
`true` from the missing-account fallback in `DesktopSnapshot.needsFunding:70`.
The condition mutation at line 69 survived. Removing the unreachable fallback
retired both sites. Removing the impossible single-seat opening fallback also
retired the `HandHistory.positionLabels:49` mutation. These are site removals,
not ordinary kills.

Targeted PIT confirmed the following kills of previously surviving changes:

| Baseline class, method and line | Mutation and distinguishing assertion |
| --- | --- |
| `BotPolicy.addPositive:205` | Accepting a zero weight at the paid-call boundary introduces an invalid fold weight. The policy test checks the exact threshold and its adjacent representable equities. |
| `BotController.current:118` | Removing the closed check accepts an otherwise current answer delivered synchronously during shutdown. The test checks accepted actions, notifications and successor scheduling. |
| `BuyInLimits.openingTotal:61` | Changing the overflow boundary to include equality reports overflow for a representable table. The test distinguishes this from insufficient headroom for replacements at the representable limit. |
| `Card.hashCode:34` | A constant zero collapses all 52 cards into one hash bucket. The test allows collisions and does not specify a numeric hash formula. |
| `DesktopTable.beginHand:80` | Without the shared-owner reset, the old human stays authorized on the next deal. The test checks the absent owner and the denied inspection. |

The privacy, blocked-payment, queue and history sections above account for the
other desktop and showdown records. The following dispositions concern the
**original** mutant at the stated line; a grouped row identifies both operators
and the reasoning for each. Conditions are evaluated under the published
domain contracts.

| Class, method and baseline line | Mutation, distinguishing inputs and disposition |
| --- | --- |
| `GameState.hasShortBlindTarget:283` | Changing `>=` to `>` only matters when the highest contribution equals the nominal blind. The caller enters this helper only if current bet differs from the highest contribution. Its final equality with the nominal blind must therefore also be false. Equivalent. |
| `SqliteProfileRepository.transaction:224` | The adapter runs the same work and commit or rollback, then discards the returned Boolean. Changing only that sentinel to false is equivalent. |
| `DesktopSnapshot.handFields:86` | The distinguishing state, a published result with a pending actor, is unreachable through this controller. `RoundState` closes betting at showdown and payment; an uncontested fold clears the pending set in `BettingRound`. The resulting `SetupView` reports seat `-1`. With no result both versions read the same seat; with a result both publish `-1`. |
| `BettingDecision.commitsRemainingStack:41` | Changing `<= 0` to `< 0` or removing the guard compares zero chips to the stack of an active actor, which is positive. Accepted chip additions are nonnegative. Both mutations give the same all-in fact. |
| `BettingDecision.facesOriginalContinuationBet:207` | Changing `<= 0` to `< 0` or removing it handles a missing continuation bet as zero. Either the current target differs from zero or a nonnegative contribution cannot be less than that target. Both remain false. |
| `BettingDecision.hasThreeBetOpportunity:173` | Non-equivalent. In funded play the first raise puts all other active seats below the new target, and matching it consumes that seat's pending turn. At the public snapshot boundary, BP-01 and NC-C03 specify supplied pending actors, raise rights and history. The current actor must be active and pending; the contract does not require re-deriving the pending set from an action log. BH-13 supplies an actor already at 40 with rights to raise after one recorded raise. A check costs zero and has no three-bet opportunity. Deleting the guard instead throws “Invalid three-bet opportunity context.” |
| `PokerHandEvaluator.winningCards:59` | Changing `<= 5` to `< 5` or dropping the break performed extra four-card evaluations and restored the candidate. The current loop stops on reaching five. Each successful removal preserves an optimal five-card subset. A card that cannot be removed belongs to every remaining optimal subset. Scanning backwards must therefore reach five before exhausting the input. The tie regression checks which equal-ranked physical card is returned and that the caller's holding is unchanged. The two historical sites are retired. |
| `BotPolicy.wagerWithSufficientEquity:141,142` | Omitting the empty-input early exit performs extra arithmetic. `PolicyRequest.requireCallScenario` already validated the same call cost, and either outcome of the equity comparison still returns empty. The other mutation replaces an already-empty optional with `Optional.empty()`. Both preserve the decision, exceptions and random draws. |
| `PolicyRequest.isActingBot:66` | Omitting the inactive veto cannot admit an inactive viewer. The remaining identity check requires the current actor, who must be pending and active in a valid game state. Equivalent. |
| `BettingRound.nextPendingActor:54` | Changing `<= seatCount` to `< seatCount` skips revisiting the acting or departing seat. The pending set is built from opponents and never contains that seat. Equivalent. |
| `AcceptedAction.isFlopContinuationBet:63` | Omitting the street guard still requires a bet with a flop-continuation opportunity. `StatsAction` rejects that opportunity on every other street before an accepted action can exist. Equivalent. |
| `FundingCapacity.additionWithinTableLimit:45` | At equality, changing `>` to `>=` returns zero early. Outside chips are nonnegative for a funded seat, and the original caps them by zero remaining capacity. Equivalent. |
| `CallValue.isValidEquity:26` | Removing the finiteness check leaves the inclusive unit-interval checks. NaN fails the comparisons, positive infinity exceeds one and negative infinity is below zero. Both paths reject the same inputs with the same exception. |
| `SqliteChipLedger.recordHand:54` | Replacing the value returned after cleanup with true substitutes true for a saved true constant. Duplicate and conflicting receipts take different instructions. Equivalent. |
| `SqliteRecoveryLedger.wasClaimed:45,50` | The missing-row return reloads false, which PIT replaces with false. The matching-owner return reloads true, which PIT replaces with true. Neither substitution changes cursor movement, cleanup or the exception on an ownership mismatch. |

### Public betting snapshot contract regression

The four focused JUnit classes ran 126 cases with zero failures, errors or
skips. BH-13 uses a public `GameState` snapshot and isolates the betting
decision with no scheduler, storage or desktop setup. PIT names
`matchedActorMayCheckASuppliedPreflopSnapshotWithOneRaise` as the killing test
for the equality-guard mutation at `BettingDecision:173` (instruction index 5).
No production change or constructor restriction was needed.

| Current targeted PIT XML | Killed | Survived |
| --- | ---: | ---: |
| DesktopTable | 175 | 2 |
| DesktopSnapshot | 78 | 1 |
| BettingDecision | 71 | 4 |
| SqliteProfileRepository | 84 | 1 |
| SqliteChipLedger | 22 | 1 |
| SqliteRecoveryLedger | 19 | 2 |
| Six-class total | 449 | 11 |

There were zero uncovered mutants, timeouts or run errors. PIT ran four
covering tests against the missing close invalidation and 49 against the
missing solo guard. The lifecycle evidence includes rejected and repeated
close, reopen and restart, stale cursors, unauthorized inspection, handoff
and authorization expiry. The ownership arguments above establish why those
mutations preserve the supported protocol beyond the exercised examples.

The eleven survivors here and the eight in the earlier seven-class run have
individual dispositions above. For four of the nineteen, the input needed
to distinguish the mutant is unreachable: a result with a pending actor
(`DesktopSnapshot`), an inactive current actor (`PolicyRequest`), the departing
or acting seat still pending in the next-seat search (`BettingRound`), and
an accepted off-flop bet carrying flop-continuation eligibility
(`AcceptedAction`). The other fifteen give equivalent results at their stated
boundaries. The SQLite compiler-cleanup coverage adjustment is independent
of these PIT classifications.

This checkpoint accounted for the outstanding records from the preceding full
PIT inventory. Its scores describe only the focused selections.

### Launcher and mutation scope

PIT now includes every Java production package and their nested types. JaCoCo
keeps its existing inventory. The focused PIT run selected all 24 top-level types
outside that inventory and the previously excluded nested enum
`ShowdownResult.Status`. Four types generated mutations: `DesktopMain` **15/15**,
`GameView` **16/16**, `PlayerView` **10/10**, and `BotPersonality` **3/3**.
The other interfaces and enums generated no mutation records under `DEFAULTS`.
No mutation operators, thresholds or configured test selectors changed.

Six isolated launcher tests and two existing stdio tests passed. The launcher
still creates a single-thread owner and a separate single-thread storage
executor. Package access lets the tests exercise shutdown and reclaim both
executors even when a mutant skips cleanup. A Java 11 process smoke test also
registered an account, exited at EOF, restarted against the same database,
authenticated and loaded the funded lobby.

| Previously uncovered launcher mutation | Behavior that killed it |
| --- | --- |
| Skip serving input | A real UTF-8 profiles command must produce a successful JSON reply before EOF. |
| Skip final cleanup | After the reply and EOF, both launcher executors must be shut down. |
| Omit orderly storage shutdown | An accepted write must drain and publish its saved contents through the still-running owner. |
| Ignore the save deadline | An unfinished write must produce the specified I/O failure and be interrupted. |
| Omit restoration of the interrupt while waiting for storage | The caller must receive the interrupted-save failure with its cause and its interrupt flag set. |
| Omit shutdown of the owner | The owner must be shut down even when waiting for its close command was interrupted. |
| Omit restoration of the interrupt while waiting for the owner | The caller must receive the interrupted-connection failure with its cause and its interrupt flag set. |

The new mutation that skips the launcher from `main` is also killed. The real
entry point must report an invalid configured profile-directory path. The
deadline tests coordinate actual executor tasks with latches and control the
deadline observation without waiting for the production 15-second timeout.

The three disjoint selections (six snapshot, betting and SQLite classes; seven
rules and policy classes; four newly included classes producing mutants) cover
17 classes with **874 ordinary kills in 893 mutants**. The 19 survivors have
individual equivalence justifications above. For these selections the raw
score is **97.87%** and the equivalent-adjusted score is **874/874 (100%)**.
There were zero timeouts, uncovered mutants or run errors in these three
reports. The [comprehensive verification](#december-11-comprehensive-candidate-verification)
uses the complete project inventory. The three documented SQLite cleanup
decisions remain in the raw JaCoCo figures.

### December 11 comprehensive candidate verification

The December 11 local run verified the candidate later committed at
[`154769b`](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/commit/154769b2ed246dd28f327f5efbb92cfe29a78d8d)
on `test/final-product-quality`. PR #49 merged that tree into `main` at
[`47a262d`](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/commit/47a262d9d3425968d6316c97d004110a31126e4a).
The candidate and merge trees are identical and their executable inputs match
the verified run byte for byte. Three findings in the launcher test were corrected
during verification. The tests now declare their specific checked
exceptions and observe completion of the owner's accepted task after caller
interruption. Application code, test selection and measurement settings stayed
the same throughout the run.

| Final JaCoCo XML | Covered | Total | Missed |
| --- | ---: | ---: | ---: |
| Source lines | 6,239 | 6,239 | 0 |
| Branch outcomes | 2,231 | 2,234 | 3 |
| Cyclomatic complexity | 2,707 | 2,710 | 3 |
| Handwritten branch outcomes in the inventory | 2,228 | 2,228 | 0 |
| Handwritten complexity in the inventory | 2,707 | 2,707 | 0 |

The final XML places the three misses on the same closing braces documented in
[the bytecode analysis](#sqlite-coverage-and-java-11-resource-cleanup):
`SqliteChipLedger.java:56` and `SqliteRecoveryLedger.java:51–52`.
The separate branch calculation removes a covered and a missed outcome per
generated decision. The complexity calculation removes one missed counter per
decision. The raw XML retains all three. An independent read of the same
execution data gives full complexity for the privacy projections `GameView`
(18/18) and `PlayerView` (13/13), and for `BotPersonality` (5/5). The exempt
launcher has 9/10 complexity: its in-process entry-point test throws before
the probe after `launch`, while the successful startup and restart exercise
`main` in separate Java processes. All of its startup and shutdown mutations
were killed in the focused recheck.

The full Java suite passed 1,750 cases. The separate tagged runs passed 829
unit cases and 921 integration cases, with zero failures, errors or skips.
Checkstyle reported zero findings for main, tests and seat rules. Both SpotBugs
reports had zero findings.

The desktop suite passed 40/40 and Vite built the production renderer. The
Java 11 installed-engine smoke test registered an account, exited, restarted,
authenticated and selected a funded seat against the same SQLite database.
The ordinary Electron walkthroughs passed 13/13 and the freshly packaged
macOS arm64 application passed 13/13. Both runs used the supplied native
window focus checks. The first launch attempt inherited the IDE setting
`ELECTRON_RUN_AS_NODE=1` and exited before a window opened. Removing that
setting restored ordinary Electron startup; no application or harness change
was needed.

The packager's ad-hoc signature passed `codesign --verify --deep --strict`.
The application JAR in the build, staged Java 11 engine and signed bundle had
the same SHA-256 digest,
`c1b145ce871c83f7cb88a1b8cd148e9d45184ae2a8f213902b74fb0dca406417`.
All 13 renderer and Electron files checked inside the bundle also matched
the freshly prepared inputs byte for byte.

#### Full-project mutation result

The full Gradle build and PIT task succeeded. PIT 1.22.1 applied `DEFAULTS`
to `application`, `bot`, `desktop`, `domain`, `persistence` and `security`,
including their subpackages. The scope includes the launcher, View classes,
enums and nested types. PIT generated mutants in 132 compiled classes. The
complete XML contains 3,274 distinct
records. The comparison matched the class, method, JVM descriptor, mutator,
instruction indexes, basic blocks and source line for **all 19** reviewed
survivors. There were no additional or missing survivor identities.

| PIT disposition | Count |
| --- | ---: |
| Generated | 3,274 |
| Killed | 3,255 |
| Survived, individually established equivalent | 19 |
| Survived, non-equivalent or unresolved | 0 |
| Uncovered | 0 |
| Timed out | 0 |
| Run errors and other statuses | 0 |

The raw score is **3,255/3,274 (99.42%)**. Removing only the 19 justified
equivalents from the denominator gives **3,255/3,255 (100%)**.
The [two desktop lifecycle arguments](#public-snapshot-generations-and-action-revisions)
and the [remaining method-level dispositions](#other-pr-46-mutation-records)
apply to the verified source. PIT identifies BH-13 as the kill for the public
check-action contract. `ShowdownClaims` recorded 30/30 ordinary kills.
The launcher recorded 15/15, the two privacy projections 26/26, and
`BotPersonality` 3/3. These 44 additional mutations all appear in the full XML.

PR #46 recorded 3,202 kills from 3,243 mutants. The final run has 3,230
mutants within the earlier target inventory and 44 from the expanded scope.
The 13-site net reduction within the original inventory reflects changed
production bytecode. Retired sites are never counted as kills. Historical
results above remain tied to their original source and scope.

#### Remote CI and review status

PR #49 merged into `main` on December 11. GitHub showed no submitted reviews
for the PR. The candidate push and pull request runs passed the React and
ordinary Electron jobs, with Java build, analysis and PIT still running at
the time of the post-merge check. The merge-commit run passed React, with
Java and ordinary Electron still in progress at that check. Signed packaged
Electron results come from the local run. Instructor acceptance of the
handwritten coverage adjustment and both contributors' final manual review
remain to be confirmed.
[PR #49](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/pull/49) ·
[PR checks](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/actions/runs/48776090682) ·
[Candidate push checks](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/actions/runs/48775801734) ·
[Main checks](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/actions/runs/48777754769)
