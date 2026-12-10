# Quality checks

Run `bash ./gradlew --no-daemon build pitest` for Java and `npm test` in
`desktop` for the renderer and Electron bridge. Run `npm run test:desktop`
against the prepared engine and renderer to exercise real desktop windows.

| Check | Scope |
| --- | --- |
| JUnit | Java rules, account storage, application services and desktop controller |
| Checkstyle and SpotBugs | Java production and test code. The additional seat-rule check covers named game constants. |
| JaCoCo and PIT | Classes selected by `measuredClasses` in the [Gradle build](../build.gradle.kts). Results apply to that scope. |
| Desktop tests | React view and IPC tests, plus Electron scenarios for login, privacy, gameplay and recovery |
| Java 11 startup | The [engine smoke test](../.github/scripts/smoke_engine.py) verifies registration, SQLite restart, login and a funded lobby. |

Gradle writes the reports to `build/reports`. The [CI workflow](../.github/workflows/ci.yml)
uploads Java reports. [SpotBugs filters](../config/spotbugs/exclude.xml) identify
reviewed exceptions. The [instructor feedback](instructor-code-review.md) and
[BVA index](bva/README.md) document code conventions and test boundaries.

See the [weekly report](weekly-report/report.md) for the latest verified results.
The [archived verification record](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/blob/8284ebeb6428b3f84c577bb6afa1ef72ba28323e/docs/quality.md) retains earlier TDD checkpoints,
mutation survivors, coverage scopes and reviewed exceptions at their original revision.
