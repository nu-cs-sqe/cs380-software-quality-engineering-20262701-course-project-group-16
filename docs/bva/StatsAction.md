# StatsAction BVA

## Contract

Immutable accepted/rejected action observation. Inputs use resolved betting meaning, not an ALL_IN category. Chip additions must match action semantics; street and context must agree. Structurally invalid input is rejected even when accepted=false. Engine legality and opportunity eligibility are authoritative; this type does not reconstruct full betting rules.

[StatsActionTest](../../src/test/java/domain/model/StatsActionTest.java) retains the historical case IDs. SA-I04–I13 call the `ResolvedAction` constructor directly in `rejectsInvalidResolvedActions`. SA-I14–I28 construct a valid resolved action first, then call `StatsAction` with each outcome in `rejectsInvalidActions`. SA-V01–V17 check the outcome and fields in `retainsValidActions`.

Context aliases in the table are none=(NONE,false,false,false), open=(OPENING_RAISE,false,false,false), three=(THREE_BET,true,false,false), four=(FOUR_BET,false,false,false), opportunity/threeOpportunity=(NONE,true,false,false), cBet=(NONE,false,true,false) and faced=(NONE,false,false,true).

| ID | Methods under test | State / input | Expected output | Implemented? |
| --- | --- | --- | --- | --- |
| SA-I04 | ResolvedAction | `BettingStreet.PREFLOP, ResolvedActionType.CALL, Long.MIN_VALUE` | IllegalArgumentException | Yes |
| SA-I05 | ResolvedAction | `BettingStreet.PREFLOP, ResolvedActionType.CALL, -1L` | IllegalArgumentException | Yes |
| SA-I06 | ResolvedAction | `BettingStreet.PREFLOP, ResolvedActionType.CHECK, 1L` | IllegalArgumentException | Yes |
| SA-I07 | ResolvedAction | `BettingStreet.PREFLOP, ResolvedActionType.FOLD, 1L` | IllegalArgumentException | Yes |
| SA-I08 | ResolvedAction | `BettingStreet.PREFLOP, ResolvedActionType.CALL, 0L` | IllegalArgumentException | Yes |
| SA-I09 | ResolvedAction | `BettingStreet.FLOP, ResolvedActionType.BET, 0L` | IllegalArgumentException | Yes |
| SA-I10 | ResolvedAction | `BettingStreet.PREFLOP, ResolvedActionType.RAISE, 0L` | IllegalArgumentException | Yes |
| SA-I11 | ResolvedAction | `BettingStreet.PREFLOP, ResolvedActionType.FORCED_POST, 0L` | IllegalArgumentException | Yes |
| SA-I12 | ResolvedAction | `BettingStreet.PREFLOP, ResolvedActionType.BET, 1L` | IllegalArgumentException | Yes |
| SA-I13 | ResolvedAction | `BettingStreet.FLOP, ResolvedActionType.FORCED_POST, 1L` | IllegalArgumentException | Yes |
| SA-I14 | StatsAction | `BettingStreet.PREFLOP, ResolvedActionType.RAISE, 1L, none` | IllegalArgumentException | Yes |
| SA-I15 | StatsAction | `BettingStreet.PREFLOP, ResolvedActionType.CALL, 1L, open` | IllegalArgumentException | Yes |
| SA-I16 | StatsAction | `BettingStreet.FLOP, ResolvedActionType.RAISE, 1L, open` | IllegalArgumentException | Yes |
| SA-I17 | StatsAction | `BettingStreet.FLOP, ResolvedActionType.CALL, 1L, threeOpportunity` | IllegalArgumentException | Yes |
| SA-I18 | StatsAction | `BettingStreet.PREFLOP, ResolvedActionType.CHECK, 0L, threeOpportunity` | IllegalArgumentException | Yes |
| SA-I19 | StatsAction | `BettingStreet.PREFLOP, ResolvedActionType.FORCED_POST, 1L, threeOpportunity` | IllegalArgumentException | Yes |
| SA-I20 | StatsAction | `BettingStreet.TURN, ResolvedActionType.BET, 1L, cBet` | IllegalArgumentException | Yes |
| SA-I21 | StatsAction | `BettingStreet.PREFLOP, ResolvedActionType.CALL, 1L, faced` | IllegalArgumentException | Yes |
| SA-I22 | StatsAction | `BettingStreet.RIVER, ResolvedActionType.FOLD, 0L, faced` | IllegalArgumentException | Yes |
| SA-I23 | StatsAction | `BettingStreet.FLOP, ResolvedActionType.CALL, 1L, cBet` | IllegalArgumentException | Yes |
| SA-I24 | StatsAction | `BettingStreet.FLOP, ResolvedActionType.RAISE, 1L, cBet` | IllegalArgumentException | Yes |
| SA-I25 | StatsAction | `BettingStreet.FLOP, ResolvedActionType.CHECK, 0L, faced` | IllegalArgumentException | Yes |
| SA-I26 | StatsAction | `BettingStreet.FLOP, ResolvedActionType.BET, 1L, faced` | IllegalArgumentException | Yes |
| SA-I27 | StatsAction | `BettingStreet.PREFLOP, ResolvedActionType.FOLD, 0L, cBet` | IllegalArgumentException | Yes |
| SA-I28 | StatsAction | `BettingStreet.PREFLOP, ResolvedActionType.CHECK, 0L, faced` | IllegalArgumentException | Yes |
| SA-V01 | StatsAction | `true, BettingStreet.PREFLOP, ResolvedActionType.FORCED_POST, 1L, none` | Constructed; input values retained exactly | Yes |
| SA-V02 | StatsAction | `true, BettingStreet.PREFLOP, ResolvedActionType.CHECK, 0L, none` | Constructed; input values retained exactly | Yes |
| SA-V03 | StatsAction | `true, BettingStreet.PREFLOP, ResolvedActionType.CALL, 1L, none` | Constructed; input values retained exactly | Yes |
| SA-V04 | StatsAction | `true, BettingStreet.PREFLOP, ResolvedActionType.RAISE, 1L, open` | Constructed; input values retained exactly | Yes |
| SA-V05 | StatsAction | `true, BettingStreet.PREFLOP, ResolvedActionType.RAISE, 1L, three` | Constructed; input values retained exactly | Yes |
| SA-V06 | StatsAction | `true, BettingStreet.PREFLOP, ResolvedActionType.RAISE, 1L, four` | Constructed; input values retained exactly | Yes |
| SA-V07 | StatsAction | `true, BettingStreet.FLOP, ResolvedActionType.BET, 1L, none` | Constructed; input values retained exactly | Yes |
| SA-V08 | StatsAction | `true, BettingStreet.TURN, ResolvedActionType.RAISE, 1L, none` | Constructed; input values retained exactly | Yes |
| SA-V09 | StatsAction | `true, BettingStreet.RIVER, ResolvedActionType.CALL, Long.MAX_VALUE, none` | Constructed; input values retained exactly | Yes |
| SA-V10 | StatsAction | `true, BettingStreet.RIVER, ResolvedActionType.FOLD, 0L, none` | Constructed; input values retained exactly | Yes |
| SA-V11 | StatsAction | `false, BettingStreet.PREFLOP, ResolvedActionType.RAISE, 1L, open` | Constructed; input values retained exactly | Yes |
| SA-V12 | StatsAction | `true, BettingStreet.FLOP, ResolvedActionType.CHECK, 0L, cBet` | Constructed; input values retained exactly | Yes |
| SA-V13 | StatsAction | `true, BettingStreet.FLOP, ResolvedActionType.CALL, 1L, faced` | Constructed; input values retained exactly | Yes |
| SA-V14 | StatsAction | `true, BettingStreet.FLOP, ResolvedActionType.FOLD, 0L, faced` | Constructed; input values retained exactly | Yes |
| SA-V15 | StatsAction | `true, BettingStreet.PREFLOP, ResolvedActionType.CALL, 1L, opportunity` | Constructed; input values retained exactly | Yes |
| SA-V16 | StatsAction | `true, BettingStreet.PREFLOP, ResolvedActionType.FOLD, 0L, opportunity` | Constructed; input values retained exactly | Yes |
| SA-V17 | StatsAction | `true, BettingStreet.FLOP, ResolvedActionType.FOLD, 0L, cBet` | Constructed; input values retained exactly | Yes |

Readability follow-up (November 15): chip amount, street, raise
classification, three-bet eligibility, c-bet opening and c-bet response are named
validation responsibilities. Public constructor cases and expected results are
unchanged; no programmer-null cases or guards were added.
