# Game Setup Design

River Room starts funded tables from the Electron lobby through
`DesktopTable` and `SetupSession.startSeatedTable`. Players choose physical
seats before the first deal. The Swing preview below is a historical checkpoint.

## Goal and status

Initialize a Texas Hold'em game so it is ready for the first preflop turn. This document separates the completed Member A components from the remaining setup integration.

Member A's Week 5 components are implemented: immutable cards with value equality, a full 52-card deck, controlled shuffling, validated dealing, and immutable returned hands. The six-player dealing sequence is tested. The application GameInitializer now combines table setup and dealing into a PREFLOP state. The Swing setup preview now calls that initializer and displays the dealt state. The shared session now executes supported fold/check/call actions, advances streets
and displays results awaiting settlement; see [played-hand flow](played-hand.md).

## Requirements

- Accept 1-6 human players and fill the remaining seats with bots, for six players total.
- Assign starting chips, select a dealer, and post the small and big blinds.
- Create and shuffle a standard 52-card deck with no jokers.
- Deal two distinct hole cards to each player; 12 cards are dealt and 40 remain.
- Identify the first preflop acting player and display the initialized game in a basic Swing interface.
- Show private hole cards only to the appropriate human player and preserve the total number of chips across stacks and contributions.

The setup user story and acceptance criteria are tracked in [issue #1](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/issues/1).

## Classes and responsibilities

The project uses Java 11. The shared card/deck model belongs in `domain.model`; setup, state and statistics also belong in `domain.model`. Tests use matching packages under `src/test/java`. All components use the same `domain.model.Card` value class.

| Class or enum | Responsibility | Planned owner |
|---|---|---|
| `Rank`, `Suit` (enums) | Represent the 13 ranks and four suits | Kevin (Member A) |
| `Card` | Immutable rank/suit value; equality and hashing identify the same card | Kevin (Member A) |
| `Deck` | Own the remaining cards, shuffle them, and remove cards when dealing | Kevin (Member A) |
| `HandEvaluator` / `PokerHandEvaluator` | Shared best-five-of-seven comparison | Kevin (Member A) |
| `ShowdownResolver` / `ShowdownResult` | Find eligible winners/ties without payouts | Kevin (Member A) |
| `Localizations` | Discover and validate resources; format selected-language messages | Kevin (Member A) |
| `Player` / `PlayerState` | Hold identity, seat, chips, per-hand status, cards and contributions | Estella (Member B) |
| `GameState` | Hold players, dealer/blind positions, contributions, and current actor | Member B |
| `GameSetup` | Validate configuration and initialize the table before dealing | Estella (Member B) |
| `GameInitializer` | Coordinate injected setup and dealing operations | Kevin, shared integration |
| `InitialDeal` (package-private) | Shuffle a fresh deck, deal clockwise and copy the dealt snapshot | Kevin |
| `SetupSession` / `SetupView` | Own the match and expose public data plus explicitly revealed human cards | Kevin, shared integration |
| `GamePanel` / `Main` | Swing input, table display, English/Chinese labels and private-card handoffs | Kevin, shared interface |

`Player`, `PlayerState`, `GameState`, and `GameSetup` are implemented. The [shared contract](shared-contract.md) defines their APIs; the combined integration cases verify card/deck interoperability. The application initializer is implemented; the Swing screen calls it through SetupSession. Game rules and validation stay in Java application/model code rather than in Swing event handlers.

## Member A interface

| API | Contract |
|---|---|
| `Deck()` | Create all 52 distinct rank/suit combinations, initially unshuffled |
| `Deck(Random random)` | Same deck with a supplied shuffle source for controlled tests; reject null |
| `int remainingCards()` | Return the actual number of cards currently in the deck |
| `void shuffle()` | Reorder remaining cards without adding, removing, or duplicating them |
| `List<Card> deal(int count)` | Return an immutable independent list and remove exactly `count` cards; reject a negative count or a count above the remaining size with `IllegalArgumentException`, leaving the deck unchanged; zero returns an empty list |

Cards expose `getRank()` and `getSuit()`, reject null inputs, and compare by rank and suit. Equal card values have equal hash codes. Card rank and suit are readable by the setup/UI code. Dealt lists must not expose the deck's internal mutable storage. The deck handles cards only; it does not depend on `Player` or Swing.

For the six-player initial deal, the setup coordinator requests one card per seat in each of two rounds, beginning clockwise after the dealer. The setup coordinator associates those cards with players.

## Setup sequence

1. Validate the human-player count and create six occupied seats.
2. Assign each player's starting stack and select the dealer.
3. Set the small blind clockwise after the dealer and the big blind after the small blind; move posted chips from stacks into tracked contributions.
4. Create and shuffle the deck, then deal two rounds of hole cards.
5. Set the first preflop actor clockwise after the big blind.
6. Display seats, stacks, dealer/blind indicators, the current actor, and the appropriate private cards. Initialize the community-card area as empty.

## Decisions still to confirm together

The team selected 1,000 starting chips per player, fixed 10/20 blinds, a random first dealer, and no rebuys. These initialization settings are in `GameConfig` and the shared contract. The [game rules](../requirements/game-rules.md) distinguish the current played subset from the full match contract.

- `handContribution` includes `roundContribution`; the pot is derived from whole-hand contributions.
- Use `GameInitializer.start(humanCount)` through SetupSession to create the first PREFLOP snapshot.
- Private-card handoffs and first-turn execution are implemented; bots use a temporary legal check/call policy.

Hand evaluation and eligible winner/tie comparison are now implemented. The
existing `HandEvaluator.compare` contract is preserved: seven distinct non-null
cards per holding, unchanged inputs, and signed strength comparison. See
[showdown design](showdown.md) and [evaluator BVA](../bva/PokerHandEvaluator.md).
Supported street progression is now connected through SetupSession; bets/raises
and payouts remain future work.

## Using the deck in setup

Create a new `Deck` for each hand, call `shuffle()`, then call `deal(1)` for each occupied seat clockwise after the dealer in two rounds. The setup controller owns seat ordering and associates the returned cards with its players; Deck has no dependency on Player, bots, chips, or Swing. With six players, the initial deal consumes 12 cards and leaves 40. If a caller requests cards that are unavailable, it receives `IllegalArgumentException` and the same deck remains usable.

Tests can use `new Deck(new Random(seed))` to repeat a shuffle. Game setup should normally use `new Deck()` rather than a fixed test seed.

## BVA and TDD checkpoints

- Document BVA for each public method of each non-view, non-enum class in `docs/bva/`, following its README. Card-value methods also need documented cases; enum classes are exempt.
- Use one focused failing test or parameterized group per behavior, then the minimum passing implementation. Record meaningful RED/GREEN checkpoints in Git.
- Cover deck membership/uniqueness, card value equality, dealing boundaries on fresh and partially depleted decks, and rejection without state changes.
- For shuffling, verify preservation of card membership and count; make randomness controllable for repeatable tests. Do not rely on the assertion that every shuffle must change the order.
- Verify that the initial deal yields six two-card hands, no duplicate cards, and 40 remaining cards.
- Keep the BVA implementation status linked to actual test methods. Do not mark uniqueness complete based on a size-only test.

## Application initialization checkpoint

The application can call `application.GameInitializer.start(int humanCount)`.
Keep `GameSetup.create` as the existing table-only SETUP operation. The
coordinator combines it with a fresh Deck and returns a PREFLOP snapshot, without
implementing Swing or betting actions. Changing GameSetup itself would alter its
existing contract; a separate coordinator lets the application start a dealt
match while retaining the lower-level setup API and tests.

The default constructor uses GameConfig defaults and normal random sources.
The injected constructor takes `(GameConfig, Random dealerRandom, Random deckRandom)`
for repeatable tests and rejects null dependencies with IllegalArgumentException.
Validate human counts through GameSetup before shuffling. Deal one card per seat
clockwise after the dealer, twice; rebuild PlayerState records preserving their
players, statuses and contributions, then transfer the remaining 40-card order
into GameState. Preserve the selected actor, blind positions and betting data.
A repeated start creates a separate match with a new deck and identities.

The [GameInitializer BVA](../bva/GameInitializer.md) maps all 16 passing cases
and records its RED/GREEN checkpoints (570 tests at that historical stage). The
existing GameSetup tests and SETUP contract remain unchanged. The Swing session and screen are described below.


## Swing setup preview

Launch `ui.Main` using `bash ./gradlew run`. `Main` creates the window on the
Swing event thread and hides private cards when the window deactivates.
`GamePanel` accepts a human count, displays six occupied seats, chips,
dealer/blinds, first actor, pot and deck remainder, and begins with community cards
empty. Fold/check/call controls, public board/status updates and real pending
results are now connected through the session; bots act automatically.

`SetupSession` owns the real GameState and calls GameInitializer. Its immutable
SetupView contains public players, positions, pot/remainder and only explicitly
revealed cards for the selected human. The screen never receives the internal
state or the deck. Human selection, invalid input and restart hide cards. A failed restart preserves the prior match. This is a shared-computer
handoff, not an authenticated restriction on selecting human seats.

The labels live in UTF-8 English and Chinese bundles. The startup language
selector discovers configured languages, defaults to English independently of
the operating system, and formats messages with the selected locale. Changing
language preserves the match and viewer but hides private cards. See
[localization design](localization.md) and its loader/UI BVA tables.

Session TDD: RED `bc5accd` (19 expected failures), GREEN `88a535b` (20 cases).
Original Swing checkpoints: RED `36a2975`, GREEN `58f968a`. The English-only
revision was merged through PR #11 (601 tests at that stage). Week 6 restores
English/Chinese support with validation and privacy tests: RED `132e255`,
GREEN `f6ad8e5`, plus the later resource-failure/regression checkpoints recorded
in the [weekly report](../weekly-reports.md).

Component tests run on the Swing event thread with real session/setup/deck/state
classes and controlled randomness. They cover errors, private reveals/handoffs,
restart, language changes and the focus-loss callback. Offscreen renders check
layout; native focus delivery and a teammate desktop walkthrough remain manual
checks. [Quality results](../quality.md) report the latest measured suite.

## Separate setup and dealing tests

GameInitializer accepts setup/deal operations at its package composition boundary.
The public constructors still wire real GameSetup and InitialDeal with the same
random sources and validation. This separates orchestration tests from real
component integration without adding a mocking library. InitialDeal constructs
cards/player snapshots; GameInitializer.start constructs neither.

GameInitializerTest uses controlled operations and immutable value fixtures.
GameInitializerIntegrationTest retains all original dealing/chip/privacy cases;
SetupSessionIntegrationTest and Swing tests also use real components. Building
immutable value objects in a fixture does not run setup, shuffling or dealing.
