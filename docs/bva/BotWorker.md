# BotWorker BVA

The worker takes a decision function, a dispatcher and a decision budget. [BotWorkerTest](../../src/test/java/application/BotWorkerTest.java) exercises the real budget and dispatcher with controlled queues or threads. [DecisionBudgetTest](../../src/test/java/application/DecisionBudgetTest.java) isolates budget validation and expiry with a supplied clock.

The owner serializes lifecycle calls. A bounded single background worker receives
immutable input; callbacks are dispatched to the owner and gated by job identity.

| ID | Methods | Input/state | Expected | Status |
| --- | --- | --- | --- | --- |
| BW01 | start | Controlled worker and owner queues | Computation and callback occur in their respective steps | Implemented, GREEN |
| BW02 | start/cancel | Replace queued completion; cancel queued task | No stale callback or duplicate publication | Implemented, GREEN |
| BW03 | cancel | Cancel while computation runs | Late output ignored | Implemented, GREEN |
| BW04 | start | Elapsed 9/10/11 against budget 10; nanoTime wrap; expiry after computation | Boundary timeout; no expired output | Implemented, GREEN |
| BW05 | start | Runtime/cancellation failure; rejected scheduling | Owner receives FAILED | Implemented, GREEN |
| BW06 | BotWorker.close/start | One-nanosecond budget, closed worker, duplicate close | A timely job succeeds. Closing twice shuts down once and suppresses late work. | BotWorkerTest.bw06CloseIsIdempotentAndRejectsNewWork |
| DB01 | DecisionBudget constructor / startTimer | Budgets −1, 0 and 1 ns. For 1 ns, elapsed time changes from 0 to 1. | Reject both nonpositive limits. The timer changes from running to expired at exactly 1 ns. | DecisionBudgetTest.oneNanosecondIsTheSmallestAcceptedBudget |
| BW08 | start | Interrupted worker thread | Cancel before computation; no accepted action | Implemented |
| BW07 | daemonThread | Thread creation without starting it | Named idle daemon | Implemented, GREEN |

BG01–03 in BotBackgroundIntegrationTest additionally exercise a real background
thread, owner-executor callback dispatch (historically Swing), bounded replacement queue and three live bot
turns followed by a private human handoff.

The worker also covers active owner rejection and suppressed late callbacks in `bw09ClosedOwnerDropsLateCallbacksWithoutTreatingAnActiveRejectionAsSuccess`.

The original style follow-up delegated validation to `requirePositiveDecisionBudget`.
`DecisionBudget` now owns that validation and starts a timer when each decision is queued.
DB01 covers −1/0/1 directly. BG03 now seeds
real simulation/policy randomness. Its test driver allows at most two explicit
retries after TIMED_OUT on a busy machine; other failures fail immediately.
Production still requires the user to request retry, and BW04 checks exact
budgets with a deterministic clock rather than a wall-clock speed assertion.
