# FundingCapacity BVA

| ID | Methods | Input/state | Expected | Status / evidence |
| --- | --- | --- | --- | --- |
| FC01 | acceptsRoster / maximumAddition | Raw roster total equals Long.MAX_VALUE or exceeds by one | Detect overflow without wrapping; no funding offered | GREEN, rawFundingTotalsRejectOverflowWithoutWrapping and FundingCapacityTest.overflowLeavesNoFundingCapacity |
| FC02 | acceptsRoster | Large outside balance would make winnings or replacements unpayable | Reject opening before replacing current hand | GREEN, openingFundsReserveRoomForPotentialWinnings / openingFundsReserveRoomForReplacementBots |
| FC03 | maximumAddition | Shared safe budget allows 2,000; account has 9,000 available | Offer/accept 2,000; reject 2,001 | GREEN, reportedTopUpMaximumIsAcceptedWithinTheSharedFundingBudget |
| FC04 | acceptsRoster / session continuation | Replacement roster exceeds numeric headroom after payment | No next hand; closing the paid table still works | GREEN, unsafeFutureFundingStopsBeforeStartingAnotherHand |
| FC05 | maximumAddition | Unfunded account cannot receive a representable possible win; another account exhausts shared budget | Offer zero instead of an invalid deposit | GREEN, FundingCapacityTest |
| FC06 | maximumAddition | Another account has −1, 0 or 1 chip of headroom after possible winnings and replacements | The second player may add 0, 0 or 1 chip respectively | Coverage PR #46, [parameterized integration regression](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/blob/37e088311040df7a02bdc2474b18e6ba40c46829/src/test/java/application/FundingCapacityTest.java) |

These are signed-64-bit safety bounds, not a fixed game buy-in maximum. Capacity
reserves room for account credits and up to five 1,000-chip replacement seats.
The policy is conservative at the numeric boundary. No real SQLite behavior is
claimed by these unit/real-game integration cases.

Refresh validates the new balances with the same capacity budget before publishing
its snapshot. The maximum for a second human is checked against their own
stack and balance rather than the first seat's values.
