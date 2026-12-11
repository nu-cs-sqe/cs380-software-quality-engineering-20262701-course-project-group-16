# SetupSession BVA

The historical profile-match suite named below became [FundedLifecycleIntegrationTest](../../src/test/java/application/FundedLifecycleIntegrationTest.java). Its PM cases now use the funded-table lifecycle. The [migration table](README.md#funded-table-only-migration) identifies corresponding lifetime and receipt checks.

The Week 6 played-hand extension is covered in [SessionBetting.md](SessionBetting.md).
The original setup/privacy cases remain except two retired programmer-null
inputs; see the reference-contract update in the BVA index.

The application session owns the internal GameState. SetupView is an immutable
read model containing public player records and only the selected human's cards
after explicit reveal. It never retains the internal GameState. Cards are hidden
before starting/restarting, selecting a viewer, or reporting invalid input.

| ID | Method(s) | State/input | Expected output | Status / test |
| --- | --- | --- | --- | --- |
| SS-C02 | SetupSession(); getView; hideCards | No match | Empty view; hiding is safe | Passing: noMatchHasNoDisplayAndHidingIsSafe |
| SS-N01 | revealCards | No match | IllegalStateException | Passing: cannotRevealBeforeStarting |
| SS-N02 | selectViewer | No match | IllegalStateException | Passing: cannotSelectBeforeStarting |
| SS-V01 | start; getView | 1 human | Six seats, expected human/bot split, first human selected, cards hidden; pot30, remainder40, total6000 | Passing: startsAtHumanCountBoundariesWithHiddenCards |
| SS-V02 | start; getView | 6 humans | Six seats, expected human/bot split, first human selected, cards hidden; pot30, remainder40, total6000 | Passing: startsAtHumanCountBoundariesWithHiddenCards |
| SS-I01 | start; getView | 0 humans before match | IllegalArgumentException; no view | Passing: invalidInitialStartDoesNotCreateAMatch |
| SS-I02 | start; getView | 7 humans before match | IllegalArgumentException; no view | Passing: invalidInitialStartDoesNotCreateAMatch |
| SS-I03 | start; getView | MIN_VALUE after reveal | Reject; preserve previous match and conceal cards | Passing: failedRestartKeepsMatchButHidesCards |
| SS-I04 | start; getView | 0 after reveal | Reject; preserve previous match and conceal cards | Passing: failedRestartKeepsMatchButHidesCards |
| SS-I05 | start; getView | 7 after reveal | Reject; preserve previous match and conceal cards | Passing: failedRestartKeepsMatchButHidesCards |
| SS-I06 | start; getView | MAX_VALUE after reveal | Reject; preserve previous match and conceal cards | Passing: failedRestartKeepsMatchButHidesCards |
| SS-P01 | selectViewer; revealCards; hideCards; getView | Two-human match, reveal seat1 then hide | Correct seat1 cards only; correct public positions/actor; immutable snapshots; hidden view after hide | Passing: revealShowsOnlySelectedHumanCardsAndHideClearsThem |
| SS-P02 | selectViewer; getView | Same human after reveal | Cards hidden until a new reveal | Passing: everyViewerSelectionRequiresANewReveal |
| SS-P03 | selectViewer; getView | Another human after reveal | Cards hidden until a new reveal | Passing: everyViewerSelectionRequiresANewReveal |
| SS-P05 | selectViewer; getView | Blank viewer ID | IllegalArgumentException; selected human unchanged, cards hidden | Passing: rejectsInvalidViewerAndHidesPreviousCards |
| SS-P06 | selectViewer; getView | Missing viewer ID | IllegalArgumentException; selected human unchanged, cards hidden | Passing: rejectsInvalidViewerAndHidesPreviousCards |
| SS-P07 | selectViewer; getView | Bot viewer ID | IllegalArgumentException; selected human unchanged, cards hidden | Passing: rejectsInvalidViewerAndHidesPreviousCards |
| SS-S01 | start; getView | Start a new match after revealing another human's cards | New IDs, first human selected, cards hidden, earlier view unchanged | Passing: newMatchResetsViewerAndHidesOldCards |

There are 20 passing cases. RED commit `bc5accd` ran 20 cases with 19 expected
assertion failures for missing initialization, validation and privacy behavior.
The empty-session/hide case already passed. The GREEN session passes all 20;
the session checkpoint passed 590 tests. The original Swing checkpoint passed
603 tests; the English-only revision passed 601 tests at that historical stage.
Current English/Chinese UI and resource validation cases are listed separately
in [GamePanelLocalization.md](GamePanelLocalization.md) and [Localizations.md](Localizations.md).

SetupView is a view model (course view exemption); its data and privacy are
checked through these session tests. UI callbacks use the session on the Swing
event thread. Real setup/deck/state components run with a fixed dealer stub and
seeded shuffle source; no game components are mocked.

## E06 bot application operations

See [BotTurn](BotTurn.md) and [BotTable](BotTable.md) for SB01–09, covering
getBotTurn, isCurrentBotTurn, applyBotDecision, getBotBeliefs,
invalidateBotTurns and playDepartureTurns. Invalidating work changes only the
revision; stale results preserve hand, log, learning and newly revealed cards.
Immediate automatic departure folds do not teach strategic preferences.

## Authenticated profile matches

Public startProfiles(ProfileService,List<AuthenticatedProfile>), getProfileIds and
getLifetimeStatistics are mapped by PM-C01–04 in
[lifetime BVA](LifetimeStatistics.md). Binding persists across nextHand and is
cleared by successful unprofiled start. settleHand saves lifetime deltas before
publishing paid state/match totals; failed IO is wrapped in UncheckedIOException,
leaving the original hand retryable. Existing unprofiled APIs remain in-memory.

November 16 integration retains both match-scoped BotTable/revision initialization
and profile binding in startMatch. PM-C07-before/after and PM-C08 in
ProfiledMatchIntegrationTest cover adaptive decisions through retryable settlement,
continued learning/binding and stale-turn rejection after profile-bound restart.

## Account-table entry point — Week 8

`startTable`, funding queries/top-ups, preparation/save/publication and stop/
continuation are covered in [AccountTable](AccountTable.md),
[TableFunds](TableFunds.md), [HandCompletion](HandCompletion.md) and
[PreparedSettlement](PreparedSettlement.md). Existing entry points retain
legacy match rules. These real-component tests use a fake account store;
SQLite and desktop integration remain pending.

## Week 8 background settlement

| ID | Methods | State/input boundary | Expected result |
| --- | --- | --- | --- |
| W8-E01-A1 | settleHand(worker, owner, finished); start; startProfiles; quit; nextHand | Completed but unpaid profiled hand, save queued | Reject a second settlement, restart, departure and next deal; keep exactly one worker task and the same unpaid hand. |
| W8-E01-A2 | settleHand(worker, owner, finished) | Save fails before the write or after the durable write | Owner reports failure, chips and match totals remain unchanged, and retry uses the same hand ID. Only the owner's successful callback publishes the payout; both lifetime and match counts finish at one. |
| W8-E01-A3 | settleHand(worker, owner, finished) | Worker rejects submission before any save | No callback or payment; the existing hand can be submitted again. |
| W8-E01-A4 | settleHand(worker, owner, finished) | Ready hand without profiles | Pay and report success immediately without invoking either executor. |
| W8-E01-A5 | publishSettlement(prepared) | Worker saved successfully; owner callback still queued | Reject direct publication; retain the unpaid pot and empty result until the owner callback publishes once. |

ProfiledMatchIntegrationTest uses queued executors to control ordering and a real
temporary catalog to verify durable counts. ProfileGamePanelTest verifies the
actual worker and event thread with a gated save. W8-E01-A5 is exercised by
`savedAsyncHandWaitsForOwnerBeforePublishing`, observed RED before restoring the
publication guard and GREEN afterward.
