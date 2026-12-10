# Hand progression

Java accepts an action only from the current player at the observed revision.
The betting engine checks its cost and raise rights, updates chips and records
the accepted action. A closed betting round advances the street. An all-in
runout deals the remaining board without asking for a decision.

At a shared table, the current owner authorizes private-card access. A handoff
conceals the previous player's cards. Public history contains only disclosed
cards and public actions. React uses that history for replay.

After betting and required disclosures finish, Java prepares settlement, saves
the affected accounts and publishes the paid result. A failed save can be
retried with the same hand ID. A new deal requires a paid hand and a funded
human seat.

[Betting rules](../requirements/game-rules.md) · [Showdown](showdown.md) ·
[Desktop commands](shared-contract.md)
