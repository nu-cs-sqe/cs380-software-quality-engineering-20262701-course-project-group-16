# Weekly progress

## December 10 · Integration in progress

| Contributor | Work | Commit |
| --- | --- | --- |
| Estella Xie | Clarified wager and payout calculations, cleaned up fixtures and added native focus checks. | `087323e`, `2f13485`, `7e51a45` |
| Estella Xie | Retired Swing, moved table progression to Java, externalized SQL and retired fixed-stack play. | `326c976`, `f59c299`, `763f9d3`, `4ebc869` |
| Kevin Wang | Merged PRs #39, #40 and #41 into main. | `1a49e34`, `4dccb34`, `8284ebe` |
| Kevin Wang | Extracted betting decisions, pot settlement and hand statistics responsibilities on the feature branch. | `5d5e3b8` |

The working tree merges `8284ebe` into `5d5e3b8`. The merge is uncommitted.
A regression test reproduced a duplicate opening deal. It now verifies that
opening and continuing each deal once and publish the dealt hand’s ID.
All 34 desktop unit tests and 13 packaged Electron walkthroughs passed. A
Java 11 smoke test verified SQLite data after restart. All 1,632 JUnit tests
passed with zero skips. Checkstyle and SpotBugs reported zero findings.
Scoped JaCoCo coverage was 4,176/4,177 lines, 1,892/1,896 branches and
2,129/2,133 complexity. The PIT run was stopped before completion. [Quality report](../quality.md)

## Week 10 · November 30–December 6

Estella fixed settled balances and shared-seat privacy in `9c9acf6`. Kevin
merged the fixes in PR #38 (`580352d`). Dr. Zhang requested a manual review
against the course principles before further development (instructor feedback
commit `1ef138e`).

## Week 9 · November 23–29

Kevin moved roster and buy-in validation into Java and enabled a table to start
with one ready human (`0468c36`). Estella merged PR #36 (`58757d6`).

At that checkpoint, four Electron walkthroughs covered English and Chinese
buy-ins with one ready player, six-player private handoffs and restart, and
solo play. The recorded run passed 1,763 Java tests and 30 desktop unit tests.
Checkstyle and SpotBugs reported zero findings. PIT killed 2,566 of 2,589
mutants in scope. Measuring the desktop controller remained open under E03.
