# River Room architecture

| Owner | Responsibility |
| --- | --- |
| React renderer | Displays public snapshots and authorized private cards, collects player input, localizes text and animates recorded events. |
| Electron | Hosts the desktop window, enforces native focus for private requests and carries messages over the Java process pipes. |
| Java desktop controller | Authenticates local accounts, validates commands, progresses bot turns and publishes snapshots. |
| Java application and domain | Fund seats, deal cards, apply legal actions, rank hands, pay pots and calculate statistics. |
| SQLite through Java | Persists profile credentials, balances, completed hand receipts, chip history and recovery claims. |

A player action goes from the renderer through Electron to the Java controller.
The controller checks the observed hand and revision before updating the session.
Bot calculation and settlement writes run in the background. Their results return
to the session owner before the next public snapshot is published.

- [Game setup](game-setup.md) and [hand progression](played-hand.md)
- [Desktop commands and account contract](shared-contract.md)
- [Showdown and payouts](showdown.md)
- [Locale resources](localization.md)
- [Quality checks](../quality.md) and [boundary tests](../bva/README.md)
