# Funded table setup

1. The Java lobby validates each ready account's physical seat and buy-in. At least one
   human must be ready. Unclaimed seats are filled by bots.
2. The session binds human seats to accounts and builds the funded roster. The opening
   button is chosen at random. Later hands move it clockwise to the next eligible seat.
3. Post the blinds against the funded stacks. Deal two private cards to each participating
   player in one deal of two clockwise rounds. A six-player opening leaves 40 cards in the deck.
4. Publish the hand and its first actor. The public snapshot conceals all pocket cards.

`SessionHand` captures immutable pre-blind stacks from the dealt state and its
commitments. Accounting, the public opening event and completed-hand results
use that snapshot. Between hands `FundedTable` carries stacks forward and applies
eligible funding changes before dealing again. [Funding rules](../requirements/game-rules.md) ·
[Opening and continuation tests](../bva/CompletedStatistics.md)
