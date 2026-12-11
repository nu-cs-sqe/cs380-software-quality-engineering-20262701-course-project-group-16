# Weekly progress

[Weekly checklists and detailed reports for Weeks 5–8](../weekly-reports.md)

## Week 11 · December 7–13, 2026

### December 10 test audit on main

Kevin restored the detailed Weeks 5–8 reports and the checkpoint archive and
reviewed Java, Node and Electron tests by their intended scope. Bot scheduling
tests now use fixed turns, and isolated policy tests receive explicit legal actions.
Tests of action acceptance still exercise the betting engine. A JDBC failure double
wraps real SQLite in the rollback and resource-cleanup integration tests.

The BVA tables now point to the tests that exercise each boundary. The initializer
receives sets of zero or seven human seats for the two invalid roster sizes.
The renderer tests separate exact wager validation from localized chip formatting,
and check the final five-card board when no later street remains.
The original TDD records identify which features had observed RED and GREEN runs.
The scope corrections in this audit are retrospective. [Test scopes](../quality.md)

At the earlier audit checkpoint on `e70f8f9`, the full Gradle build passed all 1,637 Java cases. Separate runs executed 779
unit cases and 858 integration cases, with zero failures, skips or overlapping
cases. Checkstyle and SpotBugs reported zero findings. The desktop build, 37 Node
tests, 13 Electron window scenarios and the Java 11 engine restart smoke test
passed. This run did not include PIT.

### December 10 · PR #44 coverage follow-up

On the feature branch based on `961259d`, the full suite passed all 1,721 Java
test invocations with zero failures or skips. The unit run passed 817 and the
integration run passed 904. All 13 Electron window scenarios passed, including
shared-device showdown. The Node suite, React production build and Java 11
installed-engine registration/restart smoke check also passed.

| JaCoCo measure | Before | After |
| --- | ---: | ---: |
| Lines | 5,077 / 5,095 | 5,079 / 5,079 |
| Branches | 2,161 / 2,178 | 2,146 / 2,146 |
| Cyclomatic complexity | 2,633 / 2,655 | 2,642 / 2,642 |

The full Gradle build and PIT run passed in 40 minutes 57 seconds. PIT killed
3,050 of 3,052 mutations (99.93% strictly killed). Two survived, zero timed
out and zero lacked coverage. Those outcomes keep both survivors in the
denominator. The [contract review](../quality.md#mutation-contract-limits)
explains the constant card hash and the discarded SQLite transaction return.
Checkstyle and SpotBugs recorded zero findings. The unit and integration
test inventories matched the full suite with zero overlaps or omissions.

The desktop diagnostics killed 98 of 98 mutations in the account, request bridge,
recovery and lobby classes, and 256 of 256 mutations in the table and snapshot
classes. These diagnostic selections support the desktop changes.

Both JaCoCo reports use the same measured-class configuration. The denominators changed
when the ledger methods switched to single return paths, the history projection
used the existing minimum dealt-seat invariant, and the wager projection dropped
a redundant duplicate check. The betting, showdown and desktop changes also
simplified turn selection, payment transitions and card projection. The short-blind tests exercise values on both
sides of the 20-chip blind. The desktop tests distinguish a rejected payment
submission, a blocked payment and a callback arriving after shutdown. They
also verify that wrong quiz answers leave the balance unchanged and the same
challenge available. [Boundary cases](../bva/component-boundaries.md) ·
[Test provenance](../tdd/README.md#december-10-coverage-follow-up)

### December 10 rubric verification after PR #43

Reviewed all 52 application source files. Moving table funding into `FundedTable`
reduced `SetupSession` from 15 to 11 instance fields. Separating claims from
showdown order reduced `ShowdownChoices` from eight to six. The package has
140 import declarations across 52 files, compared with 173 across 50 before
this review. Bot equity calculation now names its inputs and result in a domain
interface. Stable collaborators and immutable snapshots retain their final fields.

Two new regression scenarios reproduced a blocked runout and a 90-chip call
where the active small blind owed only 10 after the raiser left. A desktop
integration test reproduced a departed account authorizing another hand.
New locale tests reproduced missing thousands grouping and percentage-point
units in the results display. [Observed RED and GREEN runs](../tdd/README.md)

The [rubric evidence](../quality.md#grading-rubric-evidence) links game
requirements, test scope, reports, board and automation. JaCoCo and PIT now
include seven desktop controllers/adapters and the SQL resource reader. CI
also runs the Electron walkthroughs. [CI workflow](../../.github/workflows/ci.yml)

The combined run passed all 1,698 JUnit cases. Separate tag runs passed 813 unit
and 885 integration cases. Their union matched the combined run exactly, with
zero overlaps, omissions or skips. The production and test
Checkstyle and SpotBugs reports and the additional seat-rule check had zero
findings. All 39 Node tests and 13 real Electron window scenarios passed,
along with the React production build and Java 11 registration/restart smoke test. In the desktop controller tests, real
SQLite and authentication policy are exercised with a low-cost test derivation.
The production entry point, credential restart and window scenarios use the
production password derivation.

With the expanded Java scope, JaCoCo covered 5,077 of 5,095 lines (99.65%),
2,161 of 2,178 branches (99.22%) and 2,633 of 2,655 complexity counters
(99.17%). All 109 non-View/non-Main top-level concrete Java classes are in
the measurement list. Remaining missed complexity counts were DesktopTable
(10), DesktopBridge (4), GameState and SqliteRecoveryLedger (2 each), and
DesktopSnapshot, DesktopAccounts, HandHistory and SqliteChipLedger (1 each).
The full XML reports identify the affected methods and source lines. The
100% complexity target was still open at this checkpoint.

The full Gradle build and PIT run succeeded in 47 minutes. PIT generated
3,083 mutants with its DEFAULTS operators. The XML reports 2,971 killed by
tests, 4 timed out, 97 survived and 11 had no covering test. PIT's headline
counts the four timeouts as detected (2,975/3,083). Of the 97 survivors,
41 were in DesktopTable, 18 in DesktopSnapshot and 10 in DesktopAccounts.
These survivors still need individual review for missing assertions or
equivalent behavior. The CI workflow retains the XML and HTML reports.

### December 9–10 integration

| Contributor | Completed task | Commit |
| --- | --- | --- |
| Estella Xie | Clarified Java expressions, wager calculations, payout ordering and test fixtures. Added native window-focus checks. | `6c9bcf3`, `087323e`, `2f13485`, `7e51a45` |
| Estella Xie | Retired Swing and fixed-stack play, moved table progression into Java, aligned desktop intentions with continuation rules, and moved SQLite statements into SQL resources. | `326c976`, `f59c299`, `e6dc12a`, `763f9d3`, `4ebc869` |
| Kevin Wang | Merged PR #39 on December 9, then PRs #40 and #41 on December 10. | `1a49e34`, `4dccb34`, `8284ebe` |
| Kevin Wang | Extracted betting decisions, pot settlement and hand statistics on the feature branch and merged `8284ebe` into it. PR #42 merged into main on December 10. | `5d5e3b8`, `42ab3d4`, `faa7627` |
| Kevin Wang | Restored the Weeks 5–8 reports on the feature branch. Merged the instructor’s Week 10 comments into main through PR #37. | `53f7513`, `e70f8f9` |

- [x] **BVA.** NH07 records the opening hand ID, then the next hand ID after settlement. Each ID must match exactly one deal. [Case NH07](../bva/CompletedStatistics.md) · [Funded lifecycle test](../../src/test/java/application/FundedLifecycleIntegrationTest.java)
- [x] **TDD.** The local regression exposed an opening deal that was discarded before a second deal was published. It passed after the correction included in `42ab3d4`. [Integration checkpoint](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/blob/42ab3d45cbf972daa17e41ec616379a9722050da/docs/weekly-report/report.md)
- [x] **Verify the integration checkpoint.** All 1,632 JUnit tests passed with zero skips. Checkstyle and SpotBugs reported zero findings. All 34 desktop unit tests and 13 packaged Electron walkthroughs passed. A Java 11 smoke test verified SQLite data after restart. In scope, JaCoCo covered 4,176/4,177 lines, 1,892/1,896 branches and 2,129/2,133 complexity counters. That PIT run stopped before completion. [Checkpoint results](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/blob/42ab3d45cbf972daa17e41ec616379a9722050da/docs/weekly-report/report.md)

### December 10 feature-branch review (`fbe47b3`)

- [x] **Review and refactor.** Grouped the hand, board and round inputs to `GameState`. Grouped the five `StatsAction` inputs into three and exercised every invalid-case row for both outcomes. Separated bot scheduling and cancellation, account funding, and public player views. These changes reached main through PR #43 (`68aac01`). [StatsAction cases](../bva/StatsAction.md) [Accepted actions](../bva/AcceptedAction.md) · [Game state](../bva/GameState.md) · [Hand statistics](../bva/HandStatistics.md)
- [x] **Separate session responsibilities.** Each deal owns its action log, comparison and review. Seat authentication and settlement retries have separate owners. Showdown choices keep deferred shows in order, and each holding keeps its own visibility and winner status. [Session boundaries](../bva/SessionBetting.md) · [Settlement retries](../bva/PreparedSettlement.md)
- [x] **Simplify display and decision inputs.** The setup screen reuses the seat-specific game view. Game views share immutable hand and betting-round state, and funded deals share their stake settings. The bot worker accepts a decision budget and funding capacity uses the table balance snapshot. GV-04 checks that revealing the owner's new snapshot leaves all six holdings concealed in the earlier one. [Game view](../bva/GameView.md) · [Worker deadlines](../bva/BotWorker.md) · [Funding limits](../bva/FundingCapacity.md)
- [x] **Record TDD scope.** Existing boundary and regression tests verify behavior during this refactor. There is no separately recorded new feature RED/GREEN cycle for the working-tree edits.
- [x] **Verify the earlier refactor checkpoint.** All 1,589 selected JUnit cases passed with zero skips. The selection covered domain, application, bot, persistence, integration and the desktop bridge’s per-street seat badges. Checkstyle (main, test and seat rules) and SpotBugs (main and test) reported zero findings.
- [x] **Verify the final session and view changes.** All 333 selected JUnit cases passed with zero skips or errors. The selection covered the application package, GameView, GameConfig and four desktop bridge scenarios for seat privacy, deferred showing, automatic showdown and ambiguous-commit retry. The three Checkstyle reports and both SpotBugs reports had zero findings.
- [ ] **Mutation testing.** PIT was outside this focused run.

## Week 10 · November 30–December 6, 2026

- [x] **Review request, November 30.** Dr. Zhang requested manual review against the course principles before further development (`1ef138e`). [Instructor’s original comments](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/blob/1ef138ea11b05f6d6c3a1d897c30aa89f11ff12e/docs/instructor-code-review.md)
- [x] **Fix balances and shared-seat privacy, December 5.** Estella corrected settled balances, table feedback and disclosure and strengthened tests for payouts, betting controls, statistics and localization in `9c9acf6`. She reconciled lobby readiness in `371ec66`. Kevin merged PR #38 in `580352d`.
- [x] **BVA.** With an empty stack and a 500-chip balance, 399 chips of funding headroom cannot meet the 400-chip minimum, and 400 can. SQL-C11 interleaves registration with a +150/−150 settlement. An identical retry preserves balances of 2,150 and 1,850 with one ledger entry each. [TF04](../bva/TableFunds.md) · [SQL-C11](../bva/SqliteProfileRepository.md) · [Settlement tests](../../src/test/java/persistence/SqliteHandSettlementTest.java)
- [x] **TDD.** SQL-C11 returned 2,000 instead of 2,150 before the registration change, then passed. The historical run passed 1,762 tests and killed all 13 mutants in registration and its shared SQL binding methods. The commit includes implementation and tests together. The other privacy and display regressions have test evidence, with no documented prior failing run identified for those cases. [Dated SQLite BVA and verification](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/blob/9c9acf6a5667c80e304b29e3fc9b550a63b9722f/docs/bva/SqliteProfileRepository.md)

## Week 9 · November 23–29, 2026

- [x] **Desktop gameplay, November 24.** Estella completed table, showdown, replay and localization checks (`fd16beb`). For a blank buy-in with 2,000 chips, the English walkthrough reproduced a disabled Start button. After the fix it reserved the 1,000-chip default. The Chinese walkthrough checked an explicit 400-chip buy-in. [Gameplay and boundary record](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/blob/fd16bebff8f48736c41a7983b06e2e02555cf2f5/docs/quality.md)
- [x] **Bot decisions, November 25–26.** Estella fixed folds on a locked river in `73771f1`, merged by Kevin through PR #34 (`906aa34`). Her separate branch checkpoint `e1b31c7` extends exact decisions to qualifying flop and turn positions. [River tests](../../src/test/java/application/BotRiverIntegrationTest.java) · [Earlier-street branch evidence](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/blob/e1b31c777d1d32e6248b67812ac8c145f30b5492/docs/quality.md)
- [x] **Lobby readiness, November 29 (Kevin, K01–K03).** Java validates buy-ins and returns the lineup. React displays it. One ready human can start with five bots. An account that skips Ready keeps its chips. Kevin committed `0468c36`, and Estella merged PR #36 in `58757d6`. [Original lobby report](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/blob/0468c369c3fcedd87feab4bfdea7e350616e13fa/docs/weekly-report/report.md)
- [x] **BVA.** A quote for a 500-chip balance accepts 400 and 500 and rejects 399 and 501. The lobby suite covers zero through six ready seats. [Lobby BVA](../bva/AccountTable.md) · [Quote and lineup tests](../../src/test/java/desktop/DesktopBridgeIntegrationTest.java)
- [x] **TDD for river decisions.** BR01 expected Call for Bot 5 and received Fold before the fix. BR02 passed as a settlement control. Both real-session cases passed afterward. On the separate November 26 branch, two private-royal tests failed when the bot used simulation on the flop and turn, then passed after the exact decision path was added. [River TDD record](../bva/BotPolicy.md#test-scope-and-local-tdd-record) · [Branch run](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/blob/e1b31c777d1d32e6248b67812ac8c145f30b5492/docs/quality.md)
- [ ] **TDD evidence for K01–K03.** The lobby implementation and tests landed together in `0468c36`. The walkthroughs passed. A prior failing lobby run remains unverified.
- [x] **Verify the November 29 lobby checkpoint.** Four local Electron walkthroughs passed. English and Chinese lobbies rejected invalid amounts and seated one of two signed-in players with five bots, leaving the other account’s 2,000 chips untouched. Six players passed one computer with cards hidden and preserved the hand result after restart. Solo play covered seat selection, private cards and continuation after the last human left. [Electron tests](../../desktop/e2e/room.test.mjs)
- [x] **Run the Java and desktop suites.** At the lobby checkpoint, 1,763 Java tests and 30 desktop unit tests passed. Checkstyle and SpotBugs reported zero findings, and PIT killed 2,566/2,589 mutants in scope. [Original verification](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/blob/0468c369c3fcedd87feab4bfdea7e350616e13fa/docs/weekly-report/report.md)
- [ ] **Measure the desktop controller.** E03 remained open at the November 29 checkpoint.
