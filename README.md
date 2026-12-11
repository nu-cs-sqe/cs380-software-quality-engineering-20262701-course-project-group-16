# River Room · CS380 Group 16

River Room is six-seat, no-limit Texas Hold’em for one shared computer. One to six
people play with local accounts and virtual chips. Bots fill the empty chairs.
The desktop app supports English and Simplified Chinese.

## Run the desktop app

Install Node.js 24, a JDK 11 toolchain and JDK 17 or 25 for Gradle. On macOS,
the desktop scripts locate JDKs 11 and 17 automatically. To select a different
Gradle JDK, set `GRADLE_JAVA_HOME`. On Linux or Windows, set `JAVA_HOME_11`
and `JAVA_HOME` to the toolchain and Gradle JDK directories, respectively.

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

Java owns game rules, bot decisions, account authorization and SQLite persistence.
React renders public snapshots, authorized private views and localized text.
Electron starts the local Java process and handles IPC and native window focus.
The funded account table is the only game mode. Account data defaults to
`~/.cs380-holdem`. [System design](docs/design/README.md)

## Build and verify

Set `JAVA_HOME` to JDK 17 or 25 for Gradle. At the repository root, run

```sh
bash ./gradlew --no-daemon build pitest
```

On Windows use `.\gradlew.bat --no-daemon build pitest`. If Gradle needs help
locating JDK 11, set `JAVA_HOME_11` and add
`-Porg.gradle.java.installations.fromEnv=JAVA_HOME_11`. Reports are under
`build/reports/`. To run the JSON engine directly, use `bash ./gradlew run`.

From `desktop`, after `npm ci`, run

```sh
npm test
npm run build
npm run prepare:engine
npm run test:desktop
```

CI runs the Java build, installed-engine smoke test, PIT, Node tests, React build
and Electron walkthroughs. The walkthroughs use disposable accounts on a macOS runner. [CI workflow](.github/workflows/ci.yml)

## Course evidence and exceptions

- **Coverage.** The rubric targets 100% cyclomatic coverage with View, Main and
  enum exemptions. JaCoCo now includes the Java desktop controllers and SQL
  reader. Its complexity counters alone cannot establish independent basis paths. [Quality report](docs/quality.md)
- **Mutation testing.** PIT uses its DEFAULTS operators. The report gives raw
  results by outcome. Earlier survivor reviews, including the constant-hash
  case, remain linked at their original revision. [Quality report](docs/quality.md)
- **Static analysis.** Checkstyle and SpotBugs run on production and test code.
  Reviewed SpotBugs exceptions identify the class, member and finding.
  [Exclusions](config/spotbugs/exclude.xml)
- [Grading rubric and evidence](docs/quality.md#grading-rubric-evidence) · [TDD and BDD records](docs/tdd/README.md)
- [Boundary value analysis](docs/bva/README.md) · [Weekly reports](docs/weekly-reports.md) · [Project board](https://github.com/orgs/nu-cs-sqe/projects/128)

**Contributors** · Kevin Wang (Member A) and Estella Xie (Member B)
