# River Room · CS380 Group 16

River Room is six-seat, no-limit Texas Hold’em for one shared computer. One to six
people play with local accounts and virtual chips. Bots fill the empty chairs.
The desktop app supports English and Simplified Chinese.

**Contributors** · Kevin Wang (Member A) and Estella Xie (Member B)

## Install and run

Install Node.js 24, a JDK 11 toolchain, and JDK 17 or 25 to run Gradle. On
macOS the desktop scripts look for JDKs 11 and 17. If using JDK 25 to run
Gradle, set `GRADLE_JAVA_HOME` to its installation directory. On Linux or
Windows set `JAVA_HOME_11` and `JAVA_HOME` to the toolchain and Gradle JDK
directories, respectively.

From the repository root, run

```sh
cd desktop
npm ci
npm start
```

To build a self-contained application, run `npm run package` in `desktop`.
On Apple Silicon, open `desktop/release/River Room-darwin-arm64/River Room.app`.

## Play

1. Choose a chair, sign in and confirm a buy-in of at least 400 chips. A new
   account starts with 2,000. **Start game** seats the ready players and bots.
2. On a shared computer, pass the device to the named player before revealing
   cards. The betting controls show the legal actions and the cost of a raise.
3. When the hand ends, review the winners, pot shares, refunds and chip changes.
   Each paid hand updates account balances, statistics and history together.
4. Choose **Deal next hand** to continue. At least one human needs table chips.
   Between hands, use **Manage seat funding** to top up or claim an eligible
   recovery reward. **End session** releases the remaining table reservations.

Each completed hand determines its winner or tied winners and pays the pots.
The instructor accepted this as the course win condition. [Game rules](docs/requirements/game-rules.md)

## Architecture

The **Java Model** owns the poker rules, hand evaluation, and statistics. The
**Java Controller** owns account authorization, funded-table progression, bot
scheduling, and settlement. SQLite stores balances, statistics and hand
receipts in local data, which defaults to `~/.cs380-holdem`.

The **React View** renders public snapshots and authorized private cards, collects
player input, and handles localization and animation. **Electron** hosts the
window, starts the local Java engine, relays IPC, and enforces native focus for
private-card access. At shared tables, the named seat must take over before its
cards are revealed. [System design](docs/design/README.md) ·
[Privacy and IPC contract](docs/design/shared-contract.md)

Bots use legal actions, simulated equity, and beliefs derived from opponents'
public decisions. Java can resolve supported river decisions exactly and uses
512 trials for live sampled decisions. [Decision policy](docs/bva/BotPolicy.md) ·
[Opponent learning](docs/bva/OpponentModel.md)

## Build and verify

Set `JAVA_HOME` to JDK 17 or 25 for Gradle. At the repository root, run

```sh
bash ./gradlew --no-daemon build pitest
```

On Windows use `.\gradlew.bat --no-daemon build pitest`. If Gradle needs help
locating JDK 11, set `JAVA_HOME_11` and add
`-Porg.gradle.java.installations.fromEnv=JAVA_HOME_11`. Reports are under
`build/reports/`. Run the two Java test scopes separately with
`bash ./gradlew unitTest integrationTest`. Run `bash ./gradlew jacocoTestReport`
for coverage or `bash ./gradlew pitest` for full mutation analysis. The
standalone JSON engine runs with `bash ./gradlew run`.

From `desktop`, after `npm ci`, run

```sh
npm test
npm run build
npm run prepare:engine
npm run test:desktop
```

To verify a fresh signed macOS package, run `npm run package` and set
`RIVER_ROOM_EXECUTABLE` to the app's `Contents/MacOS/River Room` executable for
`npm run test:desktop`. The walkthroughs use disposable data and require a
foreground window. CI runs the Java build, Java 11 installed-engine smoke test,
PIT, desktop tests, React build and ordinary Electron walkthroughs.
[CI workflow](.github/workflows/ci.yml)

## Final local quality

The verified implementation passed 1,750 Java tests, 40 desktop tests, and
13 walkthroughs each on ordinary and signed packaged Electron. Checkstyle
and SpotBugs reported zero findings. JaCoCo recorded 2,707/2,710 raw complexity
and 2,707/2,707 for handwritten Java. PIT killed 3,255/3,274 mutants, or
3,255/3,255 after accounting for 19 individually justified equivalents.
[Quality results and rubric evidence](docs/quality.md#grading-rubric-evidence)

- [Game rules](docs/requirements/game-rules.md) · [Statistics](docs/requirements/player-statistics.md) · [Localization](docs/design/localization.md)
- [Boundary value analysis](docs/bva/README.md) · [TDD and BDD records](docs/tdd/README.md)
- [Weekly reports](docs/weekly-reports.md) · [Project board](https://github.com/orgs/nu-cs-sqe/projects/128)
