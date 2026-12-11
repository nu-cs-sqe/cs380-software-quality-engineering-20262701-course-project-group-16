# BVA index

Use the class index below for the published input partitions and expected results. The [component boundary table](component-boundaries.md) connects current application, domain, persistence and Java desktop responsibilities to executable cases. It also covers Electron and React scenarios. [TDD and behavior evidence](../tdd/README.md) identifies which feature increments have recorded test-first evidence.

The current inventory contains 114 classes, 10 interfaces and 16 enums. The inventory counts one top-level production type per `.java` file under `src/main/java`. Nested types stay with their owner. The index maps classes and interfaces, including view projections. The course exempts enums from individual tables. Enum behavior such as a street's permitted board sizes is exercised in the owning contract. An index entry identifies a documented boundary. It does not establish exhaustive method coverage, a passing run or the development order of a test.

## Funded-table-only migration

Set-based physical seat selection replaces the former count-only opening APIs.
The setup and initializer suites keep boundary coverage for empty and oversized
rosters, invalid physical seats, and failed starts before dealing.

| Historical cases | Current regression evidence |
| --- | --- |
| PM-C01–08 and W8-E01 save and retry | `FundedLifecycleIntegrationTest` exercises the funded table against SQLite, preserving case IDs, exact statistics, bot observations, failed writes and owner-thread publication. The no-store settlement case ended with the unfunded mode. |
| LS-C01 and LS-C06 | `LifetimeStatisticsTest` verifies authenticated lifetime reads and the funded roster's six/seven account boundary. |
| LS-C02–05 | `SqliteTableIntegrationTest` and `SqliteHandSettlementTest` cover one receipt per hand, exact lifetime totals, missing accounts, invalid or stale settlements, unchanged uninvolved accounts and rollback. The statistics-only write API has retired. |
| PS-29 and DEP-03/05 | `QuitIntegrationTest` covers immediate fold, all-in eligibility, paid fund release, fresh bot identities in vacated seats and refusal to deal without a human. The previous-hand stack stays in the account. The renderer still displays a departure during the current hand. |
| Fixed-stack terminal policy | `CompletedStatisticsIntegrationTest` and `QuitIntegrationTest` retain hand payout, chip conservation, all-in departures, departed-account funding and next-hand checks. Overall match-winner expectations have retired. |

Retired Swing and fixed-stack test cases remain available in the
[historical BVA index](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/blob/8284ebeb6428b3f84c577bb6afa1ef72ba28323e/docs/bva/README.md).

## Current regression entry points

| Boundary | Cases and executable examples |
| --- | --- |
| Betting and short all-ins | [BH-13, checking a matched public snapshot](BettingHistory.md) · [Short all-ins and reopening](ShortAllInBetting.md) · [Short-blind continuation](CompletedStatistics.md#short-blind-and-last-active-regressions) |
| Funding and recovery | [Buy-ins](BuyInLimits.md) · [Funding capacity](FundingCapacity.md) · [Quiz eligibility, ownership and retry](RecoveryChallenge.md) |
| Settlement, rollback and lifetime statistics | [Prepared payment](PreparedSettlement.md) · [SQLite and exactly-once retry](SqliteProfileRepository.md) · [Funded lifecycle](../../src/test/java/application/FundedLifecycleIntegrationTest.java) |
| Showdown and private-card handoff | [Claims, disclosure and public history](component-boundaries.md#application-and-domain) · [DESK-14, immediate Java concealment](component-boundaries.md#persistence-and-java-desktop-boundary) |
| Desktop sequence, lifecycle and launcher | [DESK-15–18](component-boundaries.md#persistence-and-java-desktop-boundary) · [Launcher cases](../../src/test/java/desktop/DesktopMainLifecycleTest.java) |
| Bot and equity | [Decision policy](BotPolicy.md) · [Equity request](EquityRequest.md) · [Trial outcomes](MonteCarloEquityEstimator.md) · [Opponent learning](OpponentModel.md) |
| Bilingual renderer | [Locale tests](../../desktop/test/locales.test.mjs) · [English and Chinese window scenarios](../../desktop/e2e/room.test.mjs) |

## Reference contract update — November 15

Required application-owned references and collection elements are non-null caller
contracts. Current BVA focuses on game/domain boundaries; obsolete programmer-null
cases and their current table rows have been retired without renumbering the
remaining case IDs. Historical RED/GREEN and test counts remain dated checkpoints.
Intentional actor/aggressor absence uses Optional.empty(), hidden cards use empty
lists, and unavailable statistics use OptionalDouble. Those are still tested.
Missing or malformed external localization resources remain validated and tested.
Constructor/composition null checks and their programmer-null cases are also
retired. Java Object.equals compatibility still includes its required absent-object
case. No new null-input tests were introduced. See the [shared API contract](../instructor-code-review.md#week-7-code-review).

| Class | Analysis |
| --- | --- |
| `Card` | [Card.md](Card.md) |
| `Deck` | [Deck.md](Deck.md) |
| `HandEvaluator` (interface contract) | [HandEvaluator.md](HandEvaluator.md) |
| `PokerHandEvaluator` | [PokerHandEvaluator.md](PokerHandEvaluator.md) |
| `ShowdownResolver` | [ShowdownResolver.md](ShowdownResolver.md) |
| `ShowdownResult` | [ShowdownResult.md](ShowdownResult.md) |
| `Player` | [Player.md](Player.md) |
| `PlayerProfile` | [PlayerProfile.md](PlayerProfile.md) |
| `ProfileRepository` | [ProfileRepository.md](ProfileRepository.md) |
| `CompletedStatistics` | [CompletedStatisticsSnapshot.md](CompletedStatisticsSnapshot.md) |
| `AuthenticatedProfile` | [AuthenticatedProfile.md](AuthenticatedProfile.md) |
| `StatisticsProperties` | [StatisticsProperties.md](StatisticsProperties.md) |
| `StoredProfile` | [StoredProfile.md](StoredProfile.md) |
| `PasswordHash` | [PasswordHash.md](PasswordHash.md) |
| `PasswordHasher` | [PasswordHasher.md](PasswordHasher.md) |
| `PasswordDeriver` | [PasswordDeriver.md](PasswordDeriver.md) |
| `Pbkdf2PasswordHasher` | [Pbkdf2PasswordHasher.md](Pbkdf2PasswordHasher.md) |
| `ProfileService` | [ProfileService.md](ProfileService.md) |
| `FileProfileRepository` | [FileProfileRepository.md](FileProfileRepository.md) |
| `SqliteProfileRepository` | [SqliteProfileRepository.md](SqliteProfileRepository.md) |
| `RecoveryChallenge`, `RecoveryQuestion`, `RecoveryService`, `RecoveryStore`, `RecoveryClaim`, `SqliteRecoveryLedger` | [RecoveryChallenge.md](RecoveryChallenge.md) |
| `GameConfig` | [GameConfig.md](GameConfig.md) |
| `ActionRequest` | [ActionRequest.md](ActionRequest.md) |
| `AcceptedAction` | [AcceptedAction.md](AcceptedAction.md) |
| `PlayerState` | [PlayerState.md](PlayerState.md) |
| `BettingProgress` | [BettingProgress.md](BettingProgress.md) |
| `BettingHistory` | [BettingHistory.md](BettingHistory.md) |
| `BettingEngine` (actions, immediate departures and street advancement) | [BettingEngine.md](BettingEngine.md), [full bets/raises](FullBetting.md), [short all-ins/reopening](ShortAllInBetting.md) |
| `LegalActions` | [LegalActions.md](LegalActions.md) |
| `BettingResult` | [BettingResult.md](BettingResult.md) |
| `HandPositions` | [HandPositions.md](HandPositions.md) |
| `SeatOrder` | [SeatOrder.md](SeatOrder.md) |
| `GameState`, `HandContext`, `BoardState`, `RoundState` | [GameState.md](GameState.md) |
| `GameSetup` | [GameSetup.md](GameSetup.md) |
| `GameInitializer` | [GameInitializer.md](GameInitializer.md) |
| `ReviewedHand`, `ShowdownChoices`, `ShowdownClaims`, `ReviewCards`, `HandHistory` | [Disclosure order, voluntary shows and public history](component-boundaries.md#application-and-domain) |
| `SetupSession`, `SessionHand`, `AuthenticatedSeats`, `SettlementCycle` | [SetupSession.md](SetupSession.md), [played-hand lifecycle](SessionBetting.md), [departure](Departure.md) |
| `GameView` | [GameView.md](GameView.md) |
| `PlayerView` | [PlayerView.md](PlayerView.md) |
| `HandStatistics` / session delivery | [HandStatistics.md](HandStatistics.md) |
| `PlayStats` | [PlayStats.md](PlayStats.md), [transactional copy](CompletedStatistics.md) |
| `PotSettlement` / `Settlement` | [PotSettlement.md](PotSettlement.md) |
| `MatchStatistics` | [MatchStatistics.md](MatchStatistics.md), [lifetime integration](LifetimeStatistics.md) |
| `StatisticsView` / `NextHand` | [CompletedStatistics.md](CompletedStatistics.md) |
| `StatsAction`, `ResolvedAction` | [StatsAction.md](StatsAction.md) |
| `StatsContext` | [StatsContext.md](StatsContext.md) |
| `EquityPot` | [EquityPot.md](EquityPot.md) |
| `EquityRequest` | [EquityRequest.md](EquityRequest.md) |
| `DealSampler` | [DealSampler.md](DealSampler.md) |
| `UniformDealSampler` | [UniformDealSampler.md](UniformDealSampler.md) |
| `EquityEstimator` | [EquityEstimator.md](EquityEstimator.md) |
| `MonteCarloEquityEstimator` | [MonteCarloEquityEstimator.md](MonteCarloEquityEstimator.md) |
| `EquityEstimate` | [EquityEstimate.md](EquityEstimate.md) |
| `DecisionContext` | [DecisionContext.md](DecisionContext.md) |
| `TendencyEstimate` | [TendencyEstimate.md](TendencyEstimate.md) |
| `PublicDecision` | [PublicDecision.md](PublicDecision.md) |
| `ActionPrediction` | [ActionPrediction.md](ActionPrediction.md) |
| `OpponentBeliefs` | [OpponentBeliefs.md](OpponentBeliefs.md) |
| `OpponentModel` | [OpponentModel.md](OpponentModel.md) |
| `PotLayout` (including Layer) | [PotLayout.md](PotLayout.md) |
| `BotTurn` | [BotTurn.md](BotTurn.md) |
| `BuyInLimits` | [BuyInLimits.md](BuyInLimits.md) |
| `FundingCapacity` | [FundingCapacity.md](FundingCapacity.md) |
| `AccountTable`, `TableBalances` | [AccountTable.md](AccountTable.md) |
| `TableRoster` | [TableRoster.md](TableRoster.md) |
| `TableFunds` | [TableFunds.md](TableFunds.md) |
| `HandCompletion` | [HandCompletion.md](HandCompletion.md) |
| `PreparedSettlement` | [PreparedSettlement.md](PreparedSettlement.md) |
| `TableAccountStore` | [TableAccountStore.md](TableAccountStore.md) |
| `BotTable`, `BotCallProjection` | [BotTable.md](BotTable.md) |
| `BotComputer` | [BotComputer.md](BotComputer.md) |
| `BotWorker`, `DecisionBudget` / `BotScheduler` port | [BotWorker.md](BotWorker.md) |
| `BotController` / `BotSession` port | [BotController.md](BotController.md) |
| `CallValue`, `PolicyRequest`, `ActionDistribution`, `BotPolicy` | [Call value](CallValue.md), [policy inputs](PolicyRequest.md), [sampling](ActionDistribution.md), [decision policy](BotPolicy.md) |
| `FundedTable`, `HandPayment`, `InitialDeal`, `SetupView`, `PrivateCardHandoff` | [Funded dealing, publication and privacy](component-boundaries.md#application-and-domain) |
| `BotTurnCapture`, `BotRiverDecision` | [Captured calls and exact river outcomes](component-boundaries.md#application-and-domain) |
| `ChipHistoryEntry`, `ProfileOverview` | [Account history projections](component-boundaries.md#application-and-domain) |
| `BettingDecision`, `BettingRound`, `HandTally`, `RiverOutcomeEvaluator` | [Action costs, reopening rights, statistics and river proof](component-boundaries.md#application-and-domain) |
| `HandReceipt`, `SqlSource`, `SqliteChipLedger` | [Receipt matching, resource validation and rollback](component-boundaries.md#persistence-and-java-desktop-boundary) |
| `DesktopAccounts`, `DesktopBridge`, `DesktopLobby`, `DesktopMain`, `DesktopRecovery`, `DesktopRequest`, `DesktopSnapshot`, `DesktopTable` | [Java desktop command and snapshot boundaries](component-boundaries.md#persistence-and-java-desktop-boundary) |

[Desktop request parsing](../../src/test/java/desktop/DesktopRequestTest.java) isolates signed 64-bit JSON numbers across the 32-bit endpoints, exact unsigned chip strings, arrays, and optional flags. Explicit JSON null, a missing field, wrong primitive types and overflow are separate input partitions.

[Combined setup integration cases](setup-integration.md) cover the card/deck-to-state boundary.
[Showdown integration](../design/showdown.md) covers the initialized-card-to-result boundary.

## Writing a BVA entry

For each public method of a non-view, non-enum class, record the case ID,
input or starting state, expected result and implementation status. Link the
test that exercises the boundary.

Bot personalities are exercised through the [decision policy](BotPolicy.md). The aggression query extension is covered in [OpponentBeliefs](OpponentBeliefs.md).
