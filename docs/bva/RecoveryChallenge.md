# W8-E04 chip recovery BVA

The desktop offers practice for any signed-in profile. A profile below the
400-chip buy-in minimum can earn 200 chips for at least four correct answers
out of five. Each account can earn up to three successful rewards per local
calendar day. The existing Week 8 table contract includes balances of 1–399,
so recovery is not limited to exactly zero.

| ID | Boundary | Expected outcome |
| --- | --- | --- |
| R01 | Five distinct questions from the ten-template bank; missing or out-of-range answer | Both locales resolve every prompt and choice; reject incomplete/invalid answers. |
| R02 | Three, four and five correct answers | Three earns nothing; four and five pass. Failed attempts do not count toward the daily cap. |
| R03 | Balance 0, 199, 399 or 400 | Eligible below 400; 400 is practice only. Each success adds exactly 200. |
| R04 | Third versus fourth success on the same local day; next local midnight | Third succeeds; fourth is blocked while underfunded; a new claim can earn a reward next day. |
| R05 | Replay same challenge after midnight; same challenge from another account; foreign login | Do not double-credit. Reject reuse across accounts and unauthorized handles. |
| R06 | SQLite rejects the claim row; retry after correction; schema 3 database | No partial credit/history; same challenge may be retried. Upgrade keeps saved balances. |
| R07 | Before sign-in, on incomplete answers, and when switching between English and Chinese mid-quiz | Require sign-in and complete answers. Conceal the quiz on language change. Reopening for the same account restores the challenge and choice order without restoring prior selections. A successful claim appears in localized history. |
| R08 | Active hand; settled table; unseated and closed accounts | No credit may invalidate an unpaid hand's opening balance. A paid table can use a saved reward for a top-up without changing session net. Unseated/closed account credits do not reopen a table. |
| R09 | New quiz with a known random seed; English source answers | Five distinct questions per quiz; subsequent draw differs; each answer index matches the rule. |
| R10 | Earlier hand, later reward, malformed hand event type | Unified history lists the reward first without changing session net; malformed event type is rejected. |
| R11 | Packaged River Room in English and Simplified Chinese, 250 chips and four correct answers | Save 200 chips and display the reward. Buy in for 400, complete a hand, and top up by 50 without changing the saved balance. Leaving releases the reservation. Sign-in after restart shows one reward and one settlement. |
| R12 | Packaged River Room with three same-day claims and a passing fourth attempt; app restarted on the next local date | Block the fourth attempt without crediting the balance. Accept the next-date claim and save its actual date. |

`RecoveryIntegrationTest` uses a real SQLite database and fixed local clock.
The cap test restores a sub-minimum balance between successful attempts to
model spending chips in intervening hands. `AccountTableIntegrationTest`
exercises the paid-table balance update with a fake store.
The retired Swing checkpoint used `ProfileGamePanelTest`. For the current implementation, [RecoveryQuestionTest](../../src/test/java/application/RecoveryQuestionTest.java) checks the bank and seeded five-question selection. Its scoring case exercises `RecoveryChallenge.score` with the real `RecoveryQuestion.acceptsAnswer` for invalid choices.
The [Electron tests](../../desktop/e2e/room.test.mjs) use disposable SQLite
fixtures and separate Java process time zones for the local-date transition.

Question IDs and the answer key live in Java's `RecoveryQuestion`. The engine
returns only the question ID and ordered choice IDs. The English and Simplified
Chinese renderer catalogs resolve those IDs to localized prompts and labels.
[Recovery protocol](../design/localization.md#recovery-protocol) ·
[Catalog tests](../../desktop/test/locales.test.mjs)

Topics come from these existing rule tests.

| Topics | Rule tests |
| --- | --- |
| Blinds and flop | GameConfigTest; SessionBettingTest.lastPreflopDecisionAdvancesToFlopAndPreservesCommitments |
| Fold, refunds and side pots | PotLayoutTest.pl02FoldedMoneyStaysInPotsAndFoldedUncalledMoneyIsRefunded; PotSettlementTest.paysEachSidePotOnlyToEligiblePlayersAndReturnsUncalledChips |
| Ties | PotSettlementTest.splitsTiedPotAndAwardsOddChipClockwiseAfterDealer |
| Private-card handoff | SessionBettingTest.ordinaryClockwiseHandoffWrapsToSeatZeroAndConcealsCards |
| Immediate quit and all-in eligibility | QuitIntegrationTest.departingPlayersFoldImmediatelyAndReleaseTheirAccountFunds; QuitIntegrationTest.anAllInDepartureKeepsTheCurrentHandAndItsPayout |
| Top-up | AccountTableIntegrationTest.topUpsOnlyMoveExistingFundsBetweenHandsAndRejectInvalidAmounts |
