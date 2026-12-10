# Texas Hold'em - CS380 Group 16

River Room is a six-seat, no-limit Texas Hold’em desktop game for one shared computer.
One to six people can sign in locally. Each ready player chooses a buy-in of at least
400 chips from their balance. Bots fill the remaining seats. The Java engine settles
each hand and saves account balances and statistics in SQLite.

## Play River Room

On an Apple Silicon Mac, open `desktop/release/River Room-darwin-arm64/River Room.app`
after building the app. The package includes its Java runtime, fonts and artwork.

React/Electron is the supported graphical application. To run from source, install
Node.js 24, JDK 11, and JDK 17 or 25 for Gradle. On macOS the engine preparation
script defaults to JDK 17 for Gradle. Set `GRADLE_JAVA_HOME` to use JDK 25.
From the repository root:

```sh
cd desktop
npm ci
npm start
```

- Choose the number of local players. Each person selects a chair on the felt,
  signs in and confirms a buy-in. Chairs can change until **Start game**. That
  button seats the bots, picks the opening dealer and deals the first hand.
- Against bots, **Your hand** shows your own cards, with a local hide control.
  In a shared game, pass the device to the named player before revealing a hand.
  **Private seat access** handles off-turn inspection and switching owners.
  Private access expires after 30 minutes of inactivity.
- Folding keeps both cards private by default. The owner can request a voluntary
  show with the fold or change their choice while the cards are still private.
  Lobby rules control early exposure, bot preferences and optional river mucking.
- Size a bet or raise by typing a target, moving the slider, or selecting a legal
  pot fraction or all-in. For a raise, the fraction uses the pot after calling.
  **Add now** shows how many more chips the selected target costs.
- After a contested river, live hands table automatically under the default rule.
  An uncontested winner can keep both cards private. The final table shows winners,
  awards and public best fives. The full street-by-street history appears below
  the table after settlement. Choose **View detailed results** for net changes,
  refunds, side pots and statistics, then **Back to table**.
- Between hands, **View Hand History** replays completed hands. **Deal next hand**
  advances play. **Table options** manages seat funding. English and Chinese are
  available throughout.
- A new hand needs a human player with table chips. Use **Manage seat funding**
  when seated players need to top up or recover chips. If all humans have left,
  choose **End session** to return to the lobby.

Run `npm test` for desktop unit tests. After building the renderer and engine,
run `npm run test:desktop` for Electron tests with temporary accounts, or
`npm run package` to create the desktop application in `desktop/release`.
GitHub CI runs the desktop unit tests and React build alongside the Java checks.
See the [account-table contract](docs/design/shared-contract.md#week-8-account-table-api).

Live bots combine Monte Carlo equity, learned public tendencies and varied legal
decisions in the separate Java engine process.

Bot inputs contain only their own cards and public information. Match/hand/state
checks reject old results. The adaptive heuristic samples uniform opponent hands when an outcome requires estimation. See [quality checks and measurement scope](docs/quality.md).

## Contributors

- Kevin Wang (Member A)
- Estella Xie (Member B)

## Dependencies

- JDK 17 (verified locally) or JDK 25 (used by CI) to run Gradle, plus JDK 11 for compilation and tests
- JUnit Jupiter 5.10.0 (managed by Gradle)
- Gradle 9.7.1 (included wrapper; no separate Gradle installation)

## Build and test

Install a Gradle runtime JDK and JDK 11. Set `JAVA_HOME` to JDK 17 or 25 before running Gradle from the
repository root. Gradle uses the installed JDK 11 toolchain to compile and run
tests; setting `JAVA_HOME` to JDK 11 does not select the required Gradle runtime.
The first build downloads Gradle and dependencies. CI installs both JDKs automatically.

On macOS, select the locally verified JDK 25 runtime with:

```bash
export JAVA_HOME="$(/usr/libexec/java_home -v 25)"
```

On Linux or Windows, set `JAVA_HOME` to your JDK 17 or 25 installation directory.
Use JDK 25 if you want the same Gradle runtime as CI.

macOS / Linux:

```bash
bash ./gradlew clean build
bash ./gradlew test
```

Windows PowerShell:

```powershell
.\gradlew.bat clean build
.\gradlew.bat test
```

If Gradle cannot find an installed JDK 11, set `JAVA_HOME_11` to that JDK
installation directory and add
`-Porg.gradle.java.installations.fromEnv=JAVA_HOME_11` to the Gradle command.

Test reports appear at `build/reports/tests/test/index.html`.

## Java engine launcher

`bash ./gradlew installDist` prepares the Java engine and its dependencies.
The installed launcher at `build/install/sqe-course-project/bin/sqe-course-project`
starts `desktop.DesktopMain`, which reads and writes line-delimited JSON.
`bash ./gradlew run` also starts that engine and forwards standard input.
Use the desktop npm commands above for the graphical application.

The lobby uses explicit seats and chosen buy-ins. The Java controller validates
the roster and opens the game through `SetupSession.startSeatedTable`. The
funded account table is the sole supported mode. Each completed hand
determines its winners and pays its pots, as accepted by the instructor for
the course win condition.
`SetupView` and the bridge provide public snapshots and authorized private data.

## Local account backend

`ProfileService` provides `create(name, password)`, `list()`, `find(profileId)` and
`authenticate(profileId, password)`. `login` returns a verified account handle
for lifetime statistics and funded table startup. Passwords are caller-owned `char[]` values;
new registration requires 6–15 characters. Existing longer account passwords still verify. Only authentication verifies
access; list/find expose public selection metadata. IDs are generated separately
from match participants and seats.

Construct it with `new SqliteProfileRepository(dataDirectory)` and reuse the same
application-data path after restart, for example
`Path.of(System.getProperty("user.home"), ".cs380-holdem")`. Registration saves
identity and a salted PBKDF2 hash together in SQLite; plaintext passwords are
never saved. An imported account keeps its existing password and lifetime
statistics. New and imported accounts receive 2,000 virtual chips once.
`getChipBalance` takes an authenticated account handle. These saved balances
include table chips. Completed-hand results update balances, history and lifetime
statistics in one transaction. Profile history shows the saved result.
Read failures reject corrupt data without resetting it.
The Java engine serializes account operations. Funded tables save the completed
hand receipt before publishing settlement. Failed saves remain retryable.
Lifetime data survives restarts. Closing the app discards unfinished play.
The optional `cs380.profileDirectory` JVM property selects another local data
directory. The recovery quiz is available in the signed-in account dashboard
and the paid table's funding controls. Its rewards appear in chip history.
See [account design](docs/design/README.md#local-password-accounts).
## Standalone equity API

Create an `EquityRequest` from a filtered `GameView`, engine-supplied `EquityPot`
scenarios and 1–10,000 trials, then call `MonteCarloEquityEstimator.estimate`.
The result provides per-pot expected shares, eligible-pot equity and expected
payout. It handles multiway ties and side-pot eligibility without receiving the
real deck or opponents' cards. Uniform unknown hands are the initial model;
opponent learning is in `bot.learning`, varied action selection is in
`bot.policy`, and application services coordinate background session decisions. See
[equity design](docs/design/README.md#standalone-equity-e03) and
[opponent learning](docs/design/README.md#opponent-learning-e04).

## Continuous integration

The [CI workflow](.github/workflows/ci.yml) runs the build, JUnit tests,
Checkstyle, SpotBugs, JaCoCo and PIT on pushes and PRs targeting `main`. It uses
JDK 25 for Gradle and JDK 11 for compilation, tests, and an installed-engine
startup smoke test. It also uploads quality reports.
Check the actual workflow result on your PR before merging; remote execution
and required status-check enforcement still need verification after push.

Run `bash ./gradlew build` for tests/static checks/coverage and
`bash ./gradlew pitest` for mutation testing. The team suite and shared static
checks run across the project. Coverage and PIT use the documented Java inventory,
including betting/state, dealing, settlement, continuation, PlayStats, profiles,
password/storage services and bot components. These are scoped metrics. The build
also checks named table-rule constants and production formatting; see the quality
scope below.
[Quality results](docs/quality.md)
list exact scope, report paths, adapted Checkstyle rules and reviewed SpotBugs
exceptions. There is no invented metric threshold that hides findings.

## Documentation

- [Game rules and requirements](docs/requirements/game-rules.md)
- [System design and shared contract](docs/design/README.md)
- [Card/deck and setup integration](docs/design/game-setup.md)
- [Boundary value analysis](docs/bva/README.md)
- [Hand evaluation and showdown boundary](docs/design/showdown.md)
- [Played-hand application flow](docs/design/played-hand.md)
- [Localization](docs/design/localization.md)
- [Quality checks and measured results](docs/quality.md)
- [Weekly planning and progress](docs/weekly-reports.md)
- [Project board](https://github.com/orgs/nu-cs-sqe/projects/128)

## Exceptions

### Code Coverage

Coverage uses the documented Java scope, including betting, InitialDeal and the
shared session/view, statistics collectors and settlement. The rubric targets 100%
cyclomatic coverage, with View/Main/Enum exemptions. JaCoCo line, branch
and covered-complexity counters are reported separately; these do not prove
independent basis-path execution. The exact class scope and results are in
[quality.md](docs/quality.md). The complete team suite and static checks also
cover components outside that measurement scope.

### Mutation Testing

PIT uses the DEFAULTS operator group on the documented Java scope. The target
is to kill every non-equivalent mutant. Actual raw scores and each surviving
mutant's reasoning remain visible in [quality.md](docs/quality.md), including
the unresolved acceptance of a contract-preserving constant hash. Survivor reasoning and acceptance limits are documented alongside the raw score.

### Others

Static-analysis exceptions are exact reviewed class/member/pattern matches in
`config/spotbugs/exclude.xml`, explained in [quality.md](docs/quality.md).
