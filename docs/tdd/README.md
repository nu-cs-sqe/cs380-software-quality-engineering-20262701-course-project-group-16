# Test-first and behavior evidence

Record each increment by observable behavior. For RED, identify the test, its expected outcome and the failure observed before implementation. For GREEN, identify the implementation change and the passing result. Link the commit pair or dated run. If a refactor followed, describe it and the check that stayed green. Record tests added after implementation as regressions.

## Test-first changes preserved in Git

Each RED commit below precedes its GREEN descendant in this repository. The linked BVA or checkpoint record supplies the original observed test results. Some RED commits include a compilable scaffold. A commit pair demonstrates the recorded increment, while later refactors retain the regression cases.

| Behavior | RED commit | GREEN commit | Original evidence |
| --- | --- | --- | --- |
| Deck construction and valid dealing | [`102465a`](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/commit/102465a886b252ee5cce94042625f6fa654121d7) | [`630deff`](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/commit/630deffff5b0e696f28b6f1fbc505a67705d04e5) | [Deck cases](../bva/Deck.md) |
| Deck invalid requests | [`a1490c5`](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/commit/a1490c5ce803e1e031c9ddd8b35254203bd9200d) | [`3a53ede`](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/commit/3a53ede6465bc1d203b0aa23797f46a147bf52d2) | [Deck cases](../bva/Deck.md) |
| Controlled shuffle | [`8e67799`](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/commit/8e67799b92d5a932e89dadb35f0255879348fd41) | [`d2ad3b7`](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/commit/d2ad3b7375b16bc2753f4b2af7b1654550067d4c) | [Deck cases](../bva/Deck.md) |
| Original dealt-game initializer | [`2ae10c9`](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/commit/2ae10c9fb36f8f7f5933fd0b5d069c046467f5da) | [`600ad38`](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/commit/600ad38fe26a197ddc8e6e4c604b7c683ef34242) | 12 of 16 failed on RED. All 16 passed on GREEN. [Initializer](../bva/GameInitializer.md) |
| Setup session and private-card handoff | [`bc5accd`](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/commit/bc5accde8891ae5f4bb2929118ca6620d74649ed) | [`88a535b`](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/commit/88a535bff2278b2d8553cead0a3d0ea79750aa2b) | 19 of 20 failed on RED. [Session](../bva/SetupSession.md) |
| Hand evaluator input validation | [`f5fd72e`](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/commit/f5fd72e4ad99946084ab396bba1c8f684e4bf609) | [`631bb87`](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/commit/631bb87d667c6491ee89ec6ee75ec645f47743bc) | 16 expected failures, then 16 passing. [Evaluator](../bva/PokerHandEvaluator.md) |
| Five-card ranking and kickers | [`935e12b`](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/commit/935e12b9e8bc05931d460362dd7aa50822ffb931) | [`8291f17`](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/commit/8291f1700d1996863b786d99c7f20984874c82c1) | 34 of 37 ranking cases failed initially. Three ties already passed. [Evaluator](../bva/PokerHandEvaluator.md) |
| Showdown comparison | [`29442e4`](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/commit/29442e4e009276134e42287e70eef45621878875) | [`0d5172e`](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/commit/0d5172e9edc75a662fd744f81baa99853a49c74a) | 21 cases failed on the comparison scaffold, then passed. [Showdown](../bva/ShowdownResolver.md) |

The [Week 6 checkpoints](../weekly-reports.md#week-6) also preserves test-first records for the retired Swing client. Its setup, localization and GUI numbers describe those historical implementations.

## Recorded local RED and GREEN runs

These rows use contemporaneous project records. The reported counts belong to each checkpoint. No retrospective rerun of old commits was used to reconstruct a failure.

| Behavior | Observed RED | Observed GREEN and evidence |
| --- | --- | --- |
| Played-session orchestration | 28 of 29 failed against the unimplemented APIs. The existing initializer contract already passed. | The same selection plus earlier session tests passed 49 cases. [Week 6 test-run record](#played-session-run-of-november-5) |
| Accepted actions to player statistics | 25 of 28 failed before the adapter connection. Three zero-rate cases already passed. | All 28 passed after the connection. [Hand statistics](../bva/HandStatistics.md) |
| Full betting | All 45 engine boundary cases and both application scenarios initially failed. | The documented increment passed after implementation. [Full betting](../bva/FullBetting.md) |
| Short all-ins and reopening | 13 of 18 engine cases and both application scenarios failed. | The same cases passed after implementation. A separate observed short-opening regression checked a 20-chip blind against an old 40-chip increment. [Short all-in cases](../bva/ShortAllInBetting.md) |
| Local profile metadata and password accounts | Metadata orchestration/storage produced 53 expected failures. The later password increment produced 84. | The respective selections passed 53 and 84 after implementation. [Profile service](../bva/ProfileService.md) |
| Lifetime statistics | 11 cases failed against compiling stubs. | All 11 passed. LS-C06 and PM-C05 are identified as later regression coverage. [Lifetime statistics](../bva/LifetimeStatistics.md) |
| Equity sampling and estimation | Six sampler and 11 estimator invocations failed initially. | The implementation passed the focused cases. The integration scenarios and mutation follow-up have separate provenance. [Estimator](../bva/MonteCarloEquityEstimator.md) |
| Locked-river bot decision | BR01 expected CALL and observed FOLD. BR02, the original settlement control, already passed. | The corrected decision and control passed through real session and settlement. The later 979/980/981 stack cases are post-GREEN coverage. [Exact river decisions](../bva/BotPolicy.md#exact-river-decisions) |
| Localized match statistics, December 10, 2026 | From `desktop/`, `node --test --test-name-pattern='match statistics' test/locales.test.mjs` produced two failures. Observed `1000` instead of `1,000` and `12.3` instead of `12.3 个百分点`. | The same two tests passed after the formatter change. The full `npm test` run passed 39/39 and the Vite build succeeded. [Renderer tests](../../desktop/test/locales.test.mjs) · [Formatter](../../desktop/src/table-copy.mjs) |
| Departure after a raise, December 10, 2026 | Two new [engine tests](../../src/test/java/domain/model/DepartureBettingTest.java) failed. The matched caller could not advance, and the small blind owed 90 after the raiser left a live 20-chip all-in. | Both passed after round progression and state validation shared the live wager target. The matched caller can advance and the small blind owes 10. The focused suite passed 206/206. |
| Next-hand authorization, December 10, 2026 | One new [desktop bridge test](../../src/test/java/desktop/DesktopBridgeIntegrationTest.java) failed three assertions. With only a departed account signed in, the UI offered the next hand, omitted its sign-in prompt and the engine accepted the command. | The same test passed after both the snapshot and command checked for a remaining signed-in player. Rejected commands preserve the hand ID and a remaining player can sign in to resume. Three adjacent and regression cases passed together. |

### Played-session run of November 5

The Week 6 run began with 897 passing tests while integrating `main` at `11a4e00` into `feature/basic-betting` at `b03784c`. The team recorded RED and GREEN locally. The [session boundaries](../bva/SessionBetting.md) and [Swing screen boundaries](../bva/PlayedGamePanel.md) were written before implementation.

| Behavior and test scope | Observed RED | Observed GREEN |
| --- | --- | --- |
| Played-session actions and real-game integration. Gradle selection: `test --tests application.SessionBettingTest --tests integration.PlayedHandIntegrationTest`. | 28 of 29 cases failed against the unimplemented session APIs. The existing initializer rejection already passed. | The 29 cases and 20 existing setup/privacy cases passed after implementing the session actions. |
| English and Chinese action controls in the historical Swing client. Gradle selection: `test --tests ui.PlayedGamePanelTest`. | All 10 cases failed before the controls were implemented. | The same 10 cases passed with the controls in place. |
| Visible player status after all-in and result transitions. | Four cases failed on missing labels. | All four passed with translated status labels. |

The winner and tie scenarios used real game components with controlled legal deals. A separate case injected one evaluator failure and retried with the real evaluator. [Session tests](../../src/test/java/application/SessionBettingTest.java) · [Played-hand integration tests](../../src/test/java/integration/PlayedHandIntegrationTest.java) · [Historical Swing tests](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/blob/1a49e3493dd207184c44052dcac61e8204cdeefd/src/test/java/ui/PlayedGamePanelTest.java)

**Refactor and verification.** The first combined build ran 936 tests. Three older setup assertions still expected a 30-chip pot and the first bot to act. After automatic bot turns, the pot was 90 chips and the human acted next. Static analysis also identified an immutable status copy and a stable exception reference in the UI test helper. Evaluator retry and zero-cost CALL checks brought the passing count to 938. An initial PIT run killed 217 of 228 mutants and exposed gaps for the preflop bet and a human handoff with zero bot actions.

After removing a redundant actor guard and adding those assertions, `clean build --continue` passed 939 tests with clean Checkstyle and SpotBugs results. The 42 additional cases comprised 30 session, two played-hand integration and 10 Swing cases. The final PIT run killed 219 of 227 mutants, including all 43 session and 18 view mutants. Eight survived, with zero uncovered mutants, errors or timeouts. Gradle 9.7.1 ran on Java 25 with the Java 11 compilation and test toolchain.

## Observable behavior scenarios

The following Given/When/Then descriptions summarize existing executable assertions and identify where to inspect them. The repository uses JUnit, Node’s test runner and Electron window tests. These descriptions were assembled during this audit and do not establish when a scenario was agreed with a stakeholder.

| Given | When | Then | Executable scenario |
| --- | --- | --- | --- |
| A paid account is signed in and time starts at the test epoch | Its owner inspects at 1,799 seconds, then at 1,800 seconds | Inspection initially succeeds, then returns AUTH_REQUIRED. An incorrect password fails and the owner’s password restores the previous private view. | `idleSeatExpiresAtThirtyMinutesAndOnlyItsOwnerCanResumeIt` in [DesktopBridgeIntegrationTest](../../src/test/java/desktop/DesktopBridgeIntegrationTest.java) |
| A database commits a completed funded hand but the saver reports failure | The user retries settlement | Publication occurs once, the original hand receipt is reused and balances are not credited twice. | `pmC05DurableSaveFollowedByReportedFailureRetriesWithoutDoubleCounting` in [FundedLifecycleIntegrationTest](../../src/test/java/application/FundedLifecycleIntegrationTest.java) |
| Six people share one device | They pass the device between turns, play through payment and restart the room | Each handoff preserves privacy and the paid result survives restart. | `six shared seats play a hand, hide private cards and keep the paid result after restart` in [Electron scenarios](../../desktop/e2e/room.test.mjs) |

## Scope of the evidence

The [BVA index](../bva/README.md) traces current boundary expectations to code. A present-day assertion, an integration tag, a green build or a mutation kill establishes neither its original authoring date nor an earlier failure. The later extracted classes, test isolation changes, SQLite resource checks and focused DecisionBudget bounds only have the earlier feature evidence where explicitly linked above. Separate class-by-class RED commits and prior stakeholder sign-off on these behavior scenarios are unverified.
