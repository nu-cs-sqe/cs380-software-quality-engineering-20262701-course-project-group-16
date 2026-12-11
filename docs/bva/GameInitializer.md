# GameInitializer BVA

`GameInitializer.prepareTable` selects seats and a button. A funded session validates
buy-ins and supplies its funded roster to `NextHand` before `GameInitializer.deal`
uses the configured card dealer. Case NH07 in [Completed statistics and continuation
BVA](CompletedStatistics.md) records every invocation on the funded session path.

The component integration cases below use `FundedTableFixture.dealtHand` to exercise
the same table setup and dealer with controlled stacks, blinds and random sources.

## Component methods and cases

| ID | Method(s) | Input / state | Expected result | Implementation status |
| --- | --- | --- | --- | --- |
| INIT-C01 | GameInitializer(), prepareTable, deal | Default settings; two humans | Dealt PREFLOP; six players; 6,000 conserved chips; all 52 cards split into 12 hole cards and 40 remaining | Yes - `defaultInitializerStartsADealtMatch` (passing) |
| INIT-V01 | Constructor, prepareTable, deal | 1 human, dealer 0 | Two-round deal, SB 1, BB 2, actor 3 | Yes - `startsDealtMatchClockwiseAfterDealer` (passing) |
| INIT-V02 | Constructor, prepareTable, deal | 2 humans, dealer 1 | Two-round deal, SB 2, BB 3, actor 4 | Yes - same parameterized test (passing) |
| INIT-V03 | Constructor, prepareTable, deal | 5 humans, dealer 2 | Two-round deal, SB 3, BB 4, actor 5 | Yes - same parameterized test (passing) |
| INIT-V04 | Constructor, prepareTable, deal | 6 humans, dealer 3 | Two-round deal, SB 4, BB 5, actor 0 | Yes - same parameterized test (passing) |
| INIT-V05 | Constructor, prepareTable, deal | 2 humans, dealer 4 | Two-round deal, SB 5, BB 0, actor 1 | Yes - same parameterized test (passing) |
| INIT-V06 | Constructor, prepareTable, deal | 2 humans, dealer 5 | Two-round deal, SB 0, BB 1, actor 2 | Yes - same parameterized test (passing) |
| INIT-I02 | prepareTable | Empty human-seat set (0) | Reject before randomness is consumed | GameInitializerIntegrationTest.rejectsInvalidHumanCountBeforeUsingRandomness |
| INIT-I03 | prepareTable | Seven human seats (maximum is six) | Reject before randomness is consumed | Same parameterized test |
| INIT-S01 | Constructor, prepareTable, deal | Starting stack 2, blinds 1/2, dealer 0 | BB has two cards, zero chips and ALL_IN status; excluded from pending actors; pot 3, total 12 | Yes - `dealsToAnAllInBlindWithoutChangingItsStatus` (passing) |
| INIT-S02 | prepareTable and deal | Start one-human match, reject seven humans, then start six-human match on same initializer | Fresh full deck and identities per match; correct continuing shuffle sequence; previous state unchanged | Yes - `repeatedStartsUseFreshDecksAndPreserveEarlierMatches` (passing) |

## Add isolated initialization tests

`application.GameInitializerTest` supplies independent setup and deal operations.
It checks the requested seats, that setup leaves cards undealt, that dealing receives
the funded table, and that both operations propagate their collaborator's failures.

The original integration cases are retained as
`integration.GameInitializerIntegrationTest`; three programmer-null dependency
cases were retired on November 15. Session tests are likewise named
`integration.SetupSessionIntegrationTest` because they run real initialization.
The package-private `InitialDeal` owns deck construction and PlayerState copying;
its behavior is checked by the real integration cases, not claimed as isolated.

All six valid dealer fixtures also check human/bot assignment, two unique cards
per seat, 40 remaining, exact clockwise dealing order, 10/20 blind contributions,
6,000 conserved chips, an empty board, preserved actor/raise sets and private
views for every seat. Real setup/deck/state components run; only the dealer's
random choice is stubbed. Deck shuffling uses seeded real Random instances.

## TDD checkpoint

RED commit `2ae10c9` ran all 16 coordinator cases: 12 expected assertion failures
for missing dealing/PREFLOP behavior and constructor validation; four existing
forwarded human-count rejection cases already passed. The GREEN implementation
passes all 16 cases. A clean full build passes 570 tests with zero failures,
errors or skips, using Gradle 9.7.1 on JDK 17 with JDK 11 compilation/tests.

At that checkpoint, the initializer supplied the state for the planned Swing
caller. Betting and bot actions were added in later increments. The current
controller opens a funded table and publishes the single dealt hand.

The former count-based cases INIT-I01 and INIT-I04 selected the same empty and seven-seat fixtures as INIT-I02 and INIT-I03. The funded API receives a seat set. The two current rows exercise the actual inputs at that boundary.
