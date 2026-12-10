# Weekly progress

[Full reports for Weeks 5–8](../weekly-reports.md)

## December 10 · Integration

**BVA.** The funded opening and the next hand must each deal exactly once and publish the ID of that deal. [NH07](../bva/CompletedStatistics.md)

**TDD evidence.** The local regression exposed a discarded opening deal, then passed after the fix included in `42ab3d4`.

| Contributor | Work | Commit |
| --- | --- | --- |
| Estella Xie | Clarified wager and payout calculations, cleaned up fixtures and added native focus checks. | `087323e`, `2f13485`, `7e51a45` |
| Estella Xie | Retired Swing, moved table progression to Java, externalized SQL and retired fixed-stack play. | `326c976`, `f59c299`, `763f9d3`, `4ebc869` |
| Kevin Wang | Merged PRs #39, #40 and #41 into main. | `1a49e34`, `4dccb34`, `8284ebe` |
| Kevin Wang | Extracted betting decisions, pot settlement and hand statistics responsibilities on the feature branch. | `5d5e3b8` |

Kevin merged `8284ebe` into the feature branch in `42ab3d4`.
A regression test reproduced a duplicate opening deal. It now verifies that
opening and continuing each deal once and publish the dealt hand’s ID.
All 34 desktop unit tests and 13 packaged Electron walkthroughs passed. A
Java 11 smoke test verified SQLite data after restart. All 1,632 JUnit tests
passed with zero skips. Checkstyle and SpotBugs reported zero findings.
Scoped JaCoCo coverage was 4,176/4,177 lines, 1,892/1,896 branches and
2,129/2,133 complexity. The PIT run was stopped before completion. [Quality report](../quality.md)

## Week 10 · November 30–December 6

**BVA.** For an empty stack, 399 available chips fall below the top-up minimum and 400 meet it. SQLite cases also cover retrying a saved settlement without paying twice. [Funding cases](../bva/TableFunds.md) · [SQLite cases](../bva/SqliteProfileRepository.md)

**TDD evidence.** Commit `9c9acf6` added the fixes and regression tests together. The history establishes regression coverage. A prior failing run is unverified.

Estella fixed settled balances and shared-seat privacy in `9c9acf6`. Kevin
merged the fixes in PR #38 (`580352d`). Dr. Zhang requested a manual review
against the course principles before further development (instructor feedback
commit `1ef138e`).

## Week 9 (November 23–29, 2026)

**BVA.** With 500 chips available, a quote accepts 400 and 500 and rejects 399 and 501. Lobby tests also cover zero through six ready players. [Lobby tests](../../src/test/java/desktop/DesktopBridgeIntegrationTest.java)

**TDD evidence.** Commit `0468c36` contains the implementation and the regression tests together. The recorded walkthroughs passed. A prior failing run is unverified.

**Kevin (K01–K03).** Move lobby readiness and buy-in checks into Java. Allow a
table to start with one ready player. Bots fill the remaining seats.

Java now returns the lineup and validates each buy-in. React displays the
result. A signed-in player who skips Ready keeps their chips.

**GUI testing.** Four local [Playwright tests](../../desktop/e2e/room.test.mjs) passed in the Electron desktop app.

- In both the English and Chinese lobbies, invalid buy-ins showed an error. With two players signed in and one ready, Start seated one human and five bots. The other account kept all 2,000 chips.
- Six players shared one computer, passed it between turns with private cards hidden, and kept the hand result after restarting.
- A solo player chose a seat and viewed their own cards. Play continued after the last human left.

**Other local checks.** 1,763 Java tests and 30 desktop unit tests passed.
Checkstyle and SpotBugs reported zero findings. PIT killed 2,566 of 2,589
mutants in the configured scope. Measuring the desktop controller is tracked under E03.

Kevin committed the lobby changes in `0468c36`. Estella merged PR #36 in `58757d6`.
