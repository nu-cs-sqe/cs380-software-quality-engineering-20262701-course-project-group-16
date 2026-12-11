# SetupSession BVA

The historical profile-match suite named below became [FundedLifecycleIntegrationTest](../../src/test/java/application/FundedLifecycleIntegrationTest.java). Its PM cases now use the funded-table lifecycle. The [migration table](README.md#funded-table-only-migration) identifies corresponding lifetime and receipt checks.

The funded entry point is `startSeatedTable`. [Funded lifecycle tests](../../src/test/java/application/FundedLifecycleIntegrationTest.java) exercise exactly one deal per opening and continuation. [Desktop lifecycle tests](../../src/test/java/desktop/DesktopTableLifecycleIntegrationTest.java) exercise the live handoff, paid history and blocked settlement.

The Week 6 setup and privacy IDs below map to their funded equivalents in
[SetupSessionIntegrationTest](../../src/test/java/integration/SetupSessionIntegrationTest.java).
The original test names retain match-era wording. No-table reveal and selection
checks are tagged unit. The remaining setup and view cases compose real game
components and are tagged integration.
[Played-hand boundaries](SessionBetting.md) ·
[Reference contracts](README.md#reference-contract-update--november-15)

The application session owns the internal GameState through SessionHand. SetupView is an immutable
read model containing public player records and only the selected human's cards
after explicit reveal. It never retains the internal GameState. Cards are hidden
before starting/restarting, selecting a viewer, or reporting invalid input.

| ID | Method(s) | State/input | Expected output | Status / test |
| --- | --- | --- | --- | --- |
| SS-C02 | SetupSession(); getView; hideCards | No match | Empty view; hiding is safe | Passing: noMatchHasNoDisplayAndHidingIsSafe |
| SS-N01 | revealCards | No match | IllegalStateException | Passing: cannotRevealBeforeStarting |
| SS-N02 | selectViewer | No match | IllegalStateException | Passing: cannotSelectBeforeStarting |
| SS-V01 | startSeatedTable; getView | One human at seat 0 | Six seats, correct human/bot split, viewer at seat 0, cards hidden; pot 30, deck 40, total 6,000 | Passing: startsAtHumanCountBoundariesWithHiddenCards |
| SS-V02 | startSeatedTable; getView | Six humans, dealer at seat 0 | Six humans, initial viewer at the acting seat 3, cards hidden; pot 30, deck 40, total 6,000 | Passing: startsAtHumanCountBoundariesWithHiddenCards |
| SS-I01 | startSeatedTable; getView | No selected seats before opening | IllegalArgumentException; no view | Passing: invalidInitialStartDoesNotCreateAMatch |
| SS-I02 | startSeatedTable; getView | Seven selected seats before opening | IllegalArgumentException; no view | Passing: invalidInitialStartDoesNotCreateAMatch |
| SS-I03 | startSeatedTable; getView | Seat Integer.MIN_VALUE after reveal | Reject; preserve previous hand and conceal cards | Passing: failedRestartKeepsMatchButHidesCards |
| SS-I04 | startSeatedTable; getView | Seat −1 after reveal | Reject; preserve previous hand and conceal cards | Passing: failedRestartKeepsMatchButHidesCards |
| SS-I05 | startSeatedTable; getView | Seat 6 after reveal | Reject; preserve previous hand and conceal cards | Passing: failedRestartKeepsMatchButHidesCards |
| SS-I06 | startSeatedTable; getView | Seat Integer.MAX_VALUE after reveal | Reject; preserve previous hand and conceal cards | Passing: failedRestartKeepsMatchButHidesCards |
| SS-P01 | selectViewer; revealCards; hideCards; getView | Two-human match, reveal seat1 then hide | Correct seat1 cards only; correct public positions/actor; immutable snapshots; hidden view after hide | Passing: revealShowsOnlySelectedHumanCardsAndHideClearsThem |
| SS-P02 | selectViewer; getView | Same human after reveal | Cards hidden until a new reveal | Passing: everyViewerSelectionRequiresANewReveal |
| SS-P03 | selectViewer; getView | Another human after reveal | Cards hidden until a new reveal | Passing: everyViewerSelectionRequiresANewReveal |
| SS-P05 | selectViewer; getView | Blank viewer ID | IllegalArgumentException; selected human unchanged, cards hidden | Passing: rejectsInvalidViewerAndHidesPreviousCards |
| SS-P06 | selectViewer; getView | Missing viewer ID | IllegalArgumentException; selected human unchanged, cards hidden | Passing: rejectsInvalidViewerAndHidesPreviousCards |
| SS-P07 | selectViewer; getView | Bot viewer ID | IllegalArgumentException; selected human unchanged, cards hidden | Passing: rejectsInvalidViewerAndHidesPreviousCards |
| SS-S01 | startSeatedTable; getView | Open a new one-human table after revealing a different seat's cards | New IDs, sole human selected, new view concealed, earlier immutable view unchanged | Passing: newMatchResetsViewerAndHidesOldCards |

At the original checkpoint RED commit `bc5accd` ran 20 cases with 19 expected
assertion failures for missing initialization, validation and privacy behavior.
The empty-session/hide case already passed. The GREEN session passes all 20;
the session checkpoint passed 590 tests. The original Swing checkpoint passed
603 tests; the English-only revision passed 601 tests at that historical stage.
The original Swing cases are preserved in [GamePanelLocalization](GamePanelLocalization.md) and [Localizations](Localizations.md). Current English and Chinese validation runs in the [renderer suite](../../desktop/test/locales.test.mjs).

SetupView is a view model whose data and privacy are checked through session tests. At this checkpoint Swing callbacks ran on the event thread. The current Java desktop uses a dedicated owner executor. Real setup/deck/state components run with a fixed dealer stub and
seeded shuffle source; no game components are mocked.

## E06 bot application operations

See [BotTurn](BotTurn.md) and [BotTable](BotTable.md) for SB01–09, covering
getBotTurn, isCurrentBotTurn, applyBotDecision, getBotBeliefs,
invalidateBotTurns and the historical playDepartureTurns operation. Invalidating work changes only the
revision; stale results preserve hand, log, learning and newly revealed cards.
Immediate automatic departure folds do not teach strategic preferences.

## Historical authenticated profile matches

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

## Historical account-table entry point — Week 8

`startTable`, funding queries/top-ups, preparation/save/publication and stop/
continuation are covered in [AccountTable](AccountTable.md),
[TableFunds](TableFunds.md), [HandCompletion](HandCompletion.md) and
[PreparedSettlement](PreparedSettlement.md). Existing entry points retain
legacy match rules. These real-component tests use a fake account store;
SQLite and desktop integration remain pending.

<a id="week-8-background-settlement"></a>

## Historical Week 8 background settlement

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
