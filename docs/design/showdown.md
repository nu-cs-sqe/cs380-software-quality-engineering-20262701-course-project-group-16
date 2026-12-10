# Showdown and payout

A sole remaining claimant wins uncontested. With multiple claimants,
`PokerHandEvaluator` compares their best five cards, including kickers.
All five community cards may play. An ace-low straight is five-high.

`ShowdownResolver` ranks eligible hands. `PotSettlement` pays the main pot
and each side pot according to its own eligible claimants. Tied winners split
that pot equally. Odd chips go clockwise after the dealer. Uncalled excess
is recorded separately as a refund.

Java controls disclosure and writes the public result. The desktop table and
replay display the same awards. [Evaluator cases](../bva/PokerHandEvaluator.md) ·
[Pot settlement cases](../bva/PotSettlement.md)
