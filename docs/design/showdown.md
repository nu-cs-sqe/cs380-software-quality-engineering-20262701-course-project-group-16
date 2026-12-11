# Showdown and payout

A sole remaining claimant wins uncontested. With multiple claimants,
`PokerHandEvaluator` compares their best five cards, including kickers.
All five community cards may play. An ace-low straight is five-high.

`ShowdownResolver` ranks eligible hands. `PotSettlement` pays the main pot
and each side pot according to its own eligible claimants. Tied winners split
that pot equally. Odd chips go clockwise after the dealer. Uncalled excess
is recorded separately as a refund.

`ShowdownClaims` owns the pending queue and withdrawn claims. It evaluates a
bot's decision, delegates publication to `ReviewCards` and advances the queue
after publication succeeds. A pending human pauses automatic progression.
Optional mucking of a hand with no claim leaves the payout unchanged.
`ReviewCards` records each public event before changing its visibility.

Java controls disclosure and publishes the result after payment. The desktop
table and replay display the same awards. [Evaluator cases](../bva/PokerHandEvaluator.md) ·
[Pot settlement cases](../bva/PotSettlement.md)
