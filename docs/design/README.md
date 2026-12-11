# River Room architecture

| Owner | Responsibility |
| --- | --- |
| React View | Displays public snapshots and authorized private cards, collects player input, localizes text and animates recorded events. |
| Electron | Hosts the desktop window, enforces native focus for private requests and carries messages over the Java process pipes. |
| Java Controller | `DesktopBridge` wires the account and storage services and supplies a `SetupSession` to `DesktopTable`. The table validates commands, coordinates bot turns and settlement, and publishes snapshots on the owner executor. |
| Java Model and application state | Domain classes apply rules and calculate outcomes. `FundedTable` tracks account reservations, departures and published session totals. `SessionHand` owns the current game state, immutable opening stacks, accepted actions and current review. |
| SQLite through Java | Persists password hashes, balances, lifetime statistics, hand receipts, chip history and recovery claims. The repository binds parameters to external SQL resources and controls transactions. |

A player action goes from the renderer through Electron to the Java controller.
The controller checks the observed hand and revision before updating the session.
Bot calculation and settlement writes run in the background. Their results return
to the owner executor before the next public snapshot is published. The engine
launcher keeps this executor available while accepted storage work drains at EOF,
so save completion can still return to the owner. [Launcher](../../src/main/java/desktop/DesktopMain.java)

- [Game setup](game-setup.md) and [hand progression](played-hand.md)
- [Desktop commands and account contract](shared-contract.md)
- [Showdown and payouts](showdown.md)
- [Locale resources](localization.md)
- [Quality checks](../quality.md) and [boundary tests](../bva/README.md)
