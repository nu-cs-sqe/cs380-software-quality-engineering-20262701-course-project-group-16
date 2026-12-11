# Legal action queries (K05)

| ID | Input / system state | Expected result | Test |
| --- | --- | --- | --- |
| LA-01 | Owes 20; stacks 19/20 | CALL costs 19/20; CHECK and RAISE unavailable | LegalActionsTest.optionsDistinguishCappedCallsShortAllInsAndFullRaises |
| LA-02 | Owes 20; stacks 21/39; full target 40 | RAISE available only at the exact all-in target; under-minimum non-all-ins and amounts over stack reject | Same |
| LA-03 | Owes 20; stacks 40/41 | Full targets 40 through stack, no separate short target; quoted and accepted call costs agree | Same |
| LA-04 | Unopened flop, BB 20, stack 960 | CHECK costs zero; BET target 20–960, reject 19 | LegalActionsTest.openingOptionsAreBetTargetsAndCheckingCostsNothing |
| LA-05 | Closed raise rights and setup state | No RAISE with closed rights; no setup actions | LegalActionsTest.closedRaiseRightsAndNonBettingPhasesDoNotAdvertiseWagers |
| LA-06 | Full target exceeds long range | Minimum absent; only exact short all-in is offered and accepted | LegalActionsTest.unrepresentableFullMinimumStillOffersExactShortAllIn |
| LA-07 (historical) | Swing wager entry in English and Chinese; invalid text, target 39, target 40 | Both invalid inputs preserve the log and hide cards; 40 raises; UI moves to next viewer | PlayedGamePanelTest.wagerUsesEngineRangeAndRejectsBadInputWithoutLeavingCardsRevealed |
| LA-08 (historical) | Swing at short-all-in-only decision | Exact target shown; greater amount rejected; exact amount accepted | PlayedGamePanelTest.shortAllInHintOffersTheExactTargetAndNoIntermediateRaise |

The current [desktop integration tests](../../src/test/java/desktop/DesktopBridgeIntegrationTest.java) cover stale and exact wager quotes, oversized presets, and one exact short all-in preset. The [native walkthroughs](../../desktop/e2e/room.test.mjs) cover the supported renderer controls.

The engine queries immutable options without applying a request or creating an
observation. The same wager bounds validate submissions. A maximum target is
the current round contribution plus the player's stack. The full minimum is the
nominal target, even if unaffordable; it is absent only if unrepresentable.
The call cost is the actual deduction, capped by the stack.
