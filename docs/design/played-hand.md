# Hand progression

Java accepts an action only from the current player at the observed revision.
The betting engine checks its cost and raise rights, updates chips and records
the accepted action. A closed betting round advances the street. An all-in
runout deals the remaining board without asking for a decision.

`BotController` schedules from the current Java state and checks the result's
turn identity on the owner executor. An accepted bot action produces an
explicit action notification. Status changes use a separate notification and
can affect snapshots without recording an action.

At a shared table, the current owner authorizes private-card access. A handoff
conceals the previous player's cards. The Java reveal handler copies the
authorized private reply and immediately conceals the session in a `finally`
block. Public history contains only disclosed cards and public actions.
`DesktopTable` keeps completed replays for the open table and releases them on
close. React uses the public events for animation and replay.

After betting and required disclosures finish, Java prepares settlement, saves
the affected accounts and publishes the paid result. A failed save can be
retried with the same hand ID and prepared payment. Hand statistics complete
from copies of the live hand collectors. The funded table publishes the
updated session totals after storage succeeds. A new deal requires a paid hand,
an actively authenticated remaining seat, and adequate funding.

[Betting rules](../requirements/game-rules.md) · [Showdown](showdown.md) ·
[Desktop commands](shared-contract.md)
