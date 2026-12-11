# Departure and later hands (K04)

| ID | Input / system state | Expected result | Test |
| --- | --- | --- | --- |
| DEP-01 | An active human leaves out of turn | Immediately record one automatic FOLD, preserve another pending actor, hide cards and reject reselection | [QuitIntegrationTest.departingPlayersFoldImmediatelyAndReleaseTheirAccountFunds](../../src/test/java/application/QuitIntegrationTest.java) |
| DEP-02 | The human actor leaves | One automatic FOLD, then next actor; no stack transfer | Same |
| DEP-03 | Funded departed seats after payment | Release their account reservations, replace the player identities with bots on the next deal, and retain the original players' completed statistics. A full next deal leaves 40 cards. | Same |
| DEP-04 | Already-all-in big blind leaves | Retains eligibility and receives payout; no extra FOLD; next hand skips the seat | QuitIntegrationTest.anAllInDepartureKeepsTheCurrentHandAndItsPayout |
| DEP-05 | Paid hand with one funded human, then that human leaves | One funded human can continue against replacement bots. After the last human leaves, another deal is rejected. A new table clears old departures. | [QuitIntegrationTest.theTableStopsDealingWhenAllHumansHaveLeft](../../src/test/java/application/QuitIntegrationTest.java) |
| DEP-06 | Unknown human ID, bot ID, or repeated leave | Reject without advancing the turn or appending an action | QuitIntegrationTest.invalidDeparturePreservesTheTurnAndAcceptedActions |
| DEP-07 (historical) | Swing leave in both languages | Fold current human, conceal cards, remove from viewer list; later seat shows departed and no card backs | PlayedGamePanelTest.leaveFoldsTheCurrentHumanAndRemovesTheirPrivateViewer |

The original K04 checkpoint queued a non-current fold until that seat's next
decision. That historical policy allowed a quitter to win if betting ended
before the queued fold. The November 16 I03 correction makes active departure
folds immediate. Cards, committed chips, fixed seats and completed statistics
are retained. Already-all-in players remain eligible for the current payout.

## Immediate departure correction — November 16, 2026

| ID | Input / system state | Expected result | Test |
| --- | --- | --- | --- |
| DEP-08 | Non-current active human at seat 4 leaves while seat 3 acts | FOLD immediately, retain actor 3 and all chips/cards; later action skips seat 4 | dep08NonCurrentQuitFoldsImmediatelyAndPreservesTheCurrentDecision |
| DEP-09 | Caller at seat 0 leaves after all but that caller and the big blind folded | Big blind wins immediately; quitter retains 980 chips, winner receives 1,030; total 6,000 and statistics complete once | dep09AQuitterWhoAlreadyActedCannotBecomeTheUncontestedWinner |
| DEP-10 | Out-of-turn quit while a bot turn is captured; recorder fails then succeeds | Failure preserves eligibility, log, learning and captured revision; retry folds once, invalidates old work and excludes quitter from the new scenario | dep10FailedDepartureRecordingPreservesEligibilityAndSupportsRetry |
| DEP-11 | Human already folded before leaving | Retire seat without another FOLD; preserve current actor and chips | dep11AnAlreadyFoldedQuitterCreatesNoDuplicateFold |
| DEP-12 | Human leaves after winning a resolved, unpaid hand | Preserve winner/result and accepted log; original payout and completion still occur once | dep12LeavingAfterAResolvedHandPreservesItsWinnerAndPendingPayment |
| DEP-13-en/zh (historical) | Non-current caller leaves through Swing after only the big blind remains | Winner/result and Settle hand become available immediately; controls/cards remain private and payout conserves chips | PlayedGamePanelTest.leavingOutOfTurnAwardsTheUncontestedHandToTheRemainingPlayer |

DEP-08/09/10 were observed as three assertion failures against the prior source.
The engine's fourteen DB invocations then failed compilation because the dedicated
automatic-departure API did not exist. Subsequent execution exposed a test fixture
mistake: Player uses identity equality, so ownership assertions now compare IDs,
seats, types, stacks and commitments. The fourteen engine cases and three session
regressions pass after implementation/assertion correction. DEP-11/12 and the
bilingual UI cases are additional boundary/regression hardening. No synthetic
Git RED/GREEN commits are claimed. Existing all-in, privacy, next-hand, invalid-ID
and repeated-quit assertions are retained under the revised immediate-fold timing.

The I03 checkpoint preceded the I07 terminal correction below. Local verification
leaves the issue's review, remote-CI and merge gates open.

## Fixed-stack continuation regressions — November 16, 2026

I07-01–04 in CompletedStatisticsIntegrationTest cover retained paid stacks and
all-in departure payouts. Six UI-I07 cases exercise zero, one and two playing
seats in both languages, including real heads-up continuation. These are
historical fixed-stack verification cases.

## Account-table departure and dead pots — Week 8

DEP-W8-01: `twoDepartingHighContributorsCannotBlockPaymentOrTheNextHand`
uses 40-chip raise/call followed by departures; the remaining player receives
110 chips and continuation deals normally. DEP-W8-02:
`aPlayerWhoHasNotInvestedCanWinAfterAllContributorsLeave` awards the same
110-chip pot to a zero-investment survivor. Both implemented/GREEN.
Account-table replacement/cash-out boundaries are in [AccountTable](AccountTable.md).

## Departure while facing an all-in

| Case | Inputs | Expected observation and test |
| --- | --- | --- |
| DEP-AI-01 | The blind is all-in for 20, the last active caller has already matched 20 and the raiser at 100 leaves. | No action is owed. The next street opens with the committed chips intact. See `matchedCallerAdvancesWhenTheHigherRaiserLeavesAnAllInOpponent` in [DepartureBettingTest](../../src/test/java/domain/model/DepartureBettingTest.java). |
| DEP-AI-02 | The small blind has put in 10, the live all-in is 20 and the raiser at 100 leaves. | The small blind may call 10 without raising. See `loneSmallBlindCallsOnlyTheLiveAllInAfterTheHigherRaiserLeaves` in [DepartureBettingTest](../../src/test/java/domain/model/DepartureBettingTest.java). |
| DEP-AUTH-01 | After payment, the departing account signs in again while the remaining accounts are idle. Then a remaining player signs in. | Both the snapshot and direct command deny a new hand at the first boundary and allow it at the second. See `aDepartedAccountCannotAuthorizeTheNextHandForIdleRemainingSeats` in [DesktopBridgeIntegrationTest](../../src/test/java/desktop/DesktopBridgeIntegrationTest.java). |
