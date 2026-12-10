# GameSetup boundary value analysis

Each case maps to the JUnit method with the same ID (hyphens become underscores).
Grouped assertions exercise the public getters at the stated boundary; no mutable state is exposed.

| ID | Public methods | State/input boundary | Expected result | Implemented |
| --- | --- | --- | --- | --- |
| GU-01 | GameSetup(); create | Default settings and two humans | Six seats; 6000 total; 30 pot; dealer within occupied seats | Yes |
| GU-04 | create | Selected physical seat -1 | IllegalArgumentException; no randomness consumed | Yes |
| GU-05 | create | Empty set of human seats | IllegalArgumentException; no randomness consumed | Yes |
| GU-06 | create | Seven selected human seats on a six-seat table | IllegalArgumentException; no randomness consumed | Yes |
| GU-07 | create | Selected physical seat 2147483647 | IllegalArgumentException; no randomness consumed | Yes |
| GU-08 | create | Seat 0 selected | Humans occupy the selected seats, bots fill the remaining seats, and all six IDs and seats are unique | Yes |
| GU-09 | create | Seats 0 and 1 selected | Humans occupy the selected seats, bots fill the remaining seats, and all six IDs and seats are unique | Yes |
| GU-10 | create | Seats 0 through 4 selected | Humans occupy the selected seats, bots fill the remaining seats, and all six IDs and seats are unique | Yes |
| GU-11 | create | All six seats selected | Humans occupy the selected seats, bots fill the remaining seats, and all six IDs and seats are unique | Yes |
| GU-12 | create | Exact shared example: six players; dealer 0; 1000 chips; blinds 10/20 | SB seat1=990; BB seat2=980; actor3; bet/raise20; pot30; total6000 | Yes |
| GU-13 | create | Dealer source selects occupied-seat index 0 | One bounded draw over all six seats; correct wrapped roles | Yes |
| GU-14 | create | Dealer source selects occupied-seat index 1 | One bounded draw over all six seats; correct wrapped roles | Yes |
| GU-15 | create | Dealer source selects occupied-seat index 2 | One bounded draw over all six seats; correct wrapped roles | Yes |
| GU-16 | create | Dealer source selects occupied-seat index 3 | One bounded draw over all six seats; correct wrapped roles | Yes |
| GU-17 | create | Dealer source selects occupied-seat index 4 | One bounded draw over all six seats; correct wrapped roles | Yes |
| GU-18 | create | Dealer source selects occupied-seat index 5 | One bounded draw over all six seats; correct wrapped roles | Yes |
| GU-19 | create | New table before Member A deals | SETUP; empty board/deck/hole cards; live actors include BB option | Yes |
| GU-20 | create | Custom 2000 chips, blinds 20/40, dealer0 | Stacks1980/1960; pot60; total12000 | Yes |
| GU-21 | create | Starting stack equals big blind:20/10/20 | BB becomes all-in, contributes forced20, cannot act/raise; total120 | Yes |
| GU-22 | create | Minimum valid config:2 chips; blinds1/2 | Correct blind deductions and all-in; no negative stacks | Yes |
| GU-23 | create | Largest safe starting stack | Six-stack total conserved after posting blinds | Yes |
| GU-24 | create | Two matches created by same setup object | Distinct hand/player IDs; previous snapshot unchanged | Yes |
| GU-25 | create | Same random seed across independent setup instances | Reproducible dealer sequence without fixing production choice | Yes |

Readability follow-up (November 15): create names human-count validation
and initial betting-progress construction; seat ordering is calculated through
one SeatOrder collaborator. Existing human-count, blinds, dealer and chip
conservation cases remain the contract.

## Physical seat selection in River Room

The desktop bridge tests each of the six solo chairs, out-of-order multiplayer
selection, duplicate chairs, out-of-range indices and a second start during
play. They check the account and bot types at the actual engine seats, private
inspection permissions and the opening public blind records. SeatOrder tests
cover skipped seats and the heads-up button/small-blind exception.

`GameSetupTest.rejectsSelectedSeatsImmediatelyOutsideTheTableBeforeChoosingADealer`
passes seat -1 and seat 6 directly to the `create(Set<Integer>)`. Both requests
are rejected before the random dealer is drawn. The existing valid-seat cases
cover the legal endpoints, seats 0 and 5.

`GU_05`, `GU_08`, `GU_11` and `GU_06` cover selections of 0, 1, 6 and 7 human seats.
The empty and oversized selections fail before the dealer draw. The valid endpoints
produce one human and five bots, or six humans. `GU_07` checks a set containing an
out-of-range seat at `Integer.MAX_VALUE`.
