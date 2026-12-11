# Quality checks

Run `bash ./gradlew --no-daemon build pitest` for Java and `npm test` in
`desktop` for the renderer and Electron bridge. Run `npm run test:desktop`
against the prepared engine and renderer to exercise real desktop windows.

| Check | Scope |
| --- | --- |
| JUnit | Java rules, account storage, application services and desktop controller |
| Checkstyle and SpotBugs | Java production and test code. The additional seat-rule check covers named game constants. |
| JaCoCo and PIT | Classes selected by `measuredClasses` in the [Gradle build](../build.gradle.kts). Results apply to that scope. |
| Desktop tests | React view and IPC tests, plus Electron scenarios for login, privacy, gameplay and recovery |
| Java 11 startup | The [engine smoke test](../.github/scripts/smoke_engine.py) verifies registration, SQLite restart, login and a funded lobby. |

## Grading rubric evidence

| Criterion | Evidence and remaining limits |
| --- | --- |
| Boundary value analysis | The [BVA index](bva/README.md) maps each top-level Java class and interface to exercised boundaries or to its implementation. [Component cases](bva/component-boundaries.md) also cover desktop behavior. Index coverage counts types, while each row identifies what its assertions actually exercise. |
| All tests pass | The [latest weekly results](weekly-report/report.md) record the full Java suite, both tag selections, Node tests, Electron window scenarios and the installed-engine restart check. |
| TDD and BDD | The [chronology](tdd/README.md) links historical RED and GREEN commits, observed local failures, and executable Given/When/Then scenarios. Earlier test-first ordering and stakeholder approval are only established where a dated record exists. |
| Test quality | Unit cases isolate the decision being asserted. Database, engine, process and window collaborations have named integration boundaries. See [test scope](#test-scope) and the coverage and mutation counts in the weekly results. |
| Required features | [Game rules](requirements/game-rules.md) and [player statistics](requirements/player-statistics.md) define acceptance. [Funded lifecycle](../src/test/java/application/FundedLifecycleIntegrationTest.java) checks settlement and continuation. [Desktop bridge tests](../src/test/java/desktop/DesktopBridgeIntegrationTest.java) and [window scenarios](../desktop/e2e/room.test.mjs) cover accounts, recovery, privacy, play and replay. |
| Project board and progress | [Weeks 5–8](weekly-reports.md) and [Weeks 9–11](weekly-report/report.md) retain dates, work and evidence. The signed-in [team board](https://github.com/orgs/nu-cs-sqe/projects/128) showed seven Done items and two Todo items on December 10. [Week 8](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/issues/28) and [Week 9](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/issues/35) issues were still open on December 10. |
| CI and main protection | The [workflow](../.github/workflows/ci.yml) runs Java analysis, React and real Electron tests. On December 10 the GitHub branch API marked main protected. Its visible rules prevented deletion and non-fast-forward updates. The [setup issue](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/issues/5) records the team’s request for required PR approval and CI. Neither requirement appeared in the effective rules, and the account could not open branch administration. |
| Team coding standard | [Project conventions](../AGENTS.md), [Checkstyle](../config/checkstyle) and [SpotBugs exceptions](../config/spotbugs/exclude.xml) document the checks that run in the build. |
| Internationalization | [Locale design](design/localization.md), the [locale tests](../desktop/test/locales.test.mjs) and the bilingual window scenarios cover text, formatting and player-facing actions. The match statistics tests exercise thousands grouping and percentage-point labels in both languages. |
| Clean Code | [Instructor feedback](instructor-code-review.md) guides review of responsibilities, parameter meaning and conditional logic. The application refactor groups funding and showdown claims with their operations. Automated analysis and regression tests support the team's own review. |

### Feature acceptance

| Player-visible feature | Executable evidence |
| --- | --- |
| Local accounts, 400-chip minimum buy-in, six-seat readiness and recovery | [Account and lobby scenarios](../src/test/java/desktop/DesktopBridgeIntegrationTest.java), [buy-in limits](../src/test/java/application/BuyInLimitsTest.java), [reward and restart windows](../desktop/e2e/room.test.mjs) |
| Deal, blinds, legal wagers, short all-ins and departures | [Deal setup](../src/test/java/integration/GameInitializerIntegrationTest.java), [short all-ins](../src/test/java/domain/model/ShortAllInBettingTest.java), [departure and live call cost](../src/test/java/domain/model/DepartureBettingTest.java) |
| Bot play and learning | [Played hands](../src/test/java/application/BotPlayedIntegrationTest.java), [exact river decisions](../src/test/java/application/BotRiverIntegrationTest.java), [opponent observations](../src/test/java/bot/learning/OpponentLearningIntegrationTest.java) |
| Hold'em ranking, pots, ties, refunds and once-only account credit | [Showdown resolution](../src/test/java/domain/model/ShowdownResolverTest.java), [pot settlement](../src/test/java/domain/model/PotSettlementTest.java), [funded lifecycle](../src/test/java/application/FundedLifecycleIntegrationTest.java) |
| Shared-seat privacy, replay and both display languages | [Hand review](../src/test/java/application/ReviewedHandTest.java), [replay](../desktop/test/hand-history.test.mjs), [desktop walkthroughs](../desktop/e2e/room.test.mjs) |
| Match and lifetime statistics | [Metric definitions](requirements/player-statistics.md), [completed-hand statistics](../src/test/java/application/CompletedStatisticsIntegrationTest.java), [storage and rollups](../src/test/java/persistence/LifetimeStorageTest.java) |

## Mutation contract limits

Two mutations have no required difference in application behavior. They remain in
the raw PIT denominator.

- Returning zero from `Card.hashCode()` changes hash distribution. Equal cards
  still have equal hashes, and hash-based collections still distinguish unequal
  cards using `equals`. The card API has no collision-rate requirement.
  [Card equality and set tests](../src/test/java/domain/model/CardTest.java)
- Replacing the `Boolean.TRUE` sentinel in the SQLite write-transaction adapter
  with `Boolean.FALSE` leaves commit, rollback and exception propagation intact.
  The void adapter discards the result of the generic transaction method.
  [SQLite transaction adapter](../src/main/java/persistence/SqliteProfileRepository.java)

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
reveal before/after losing focus. [The Week 6 TDD record](tdd/week6-session.md)
records contemporaneous failing and passing runs. Later regression or mutation
tests retain their original provenance.

Gradle writes the reports to `build/reports`. The [CI workflow](../.github/workflows/ci.yml)
uploads Java reports. [SpotBugs filters](../config/spotbugs/exclude.xml) identify
reviewed exceptions. The [instructor feedback](instructor-code-review.md) and
[BVA index](bva/README.md) document code conventions and test boundaries.

See the [weekly report](weekly-report/report.md) for the latest verified results.
The [archived verification record](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/blob/8284ebeb6428b3f84c577bb6afa1ef72ba28323e/docs/quality.md) retains earlier TDD checkpoints,
mutation survivors, coverage scopes and reviewed exceptions at their original revision.
