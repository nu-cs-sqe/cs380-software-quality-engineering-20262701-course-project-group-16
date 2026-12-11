# AuthenticatedProfile BVA

The historical profile-match suite named below became [FundedLifecycleIntegrationTest](../../src/test/java/application/FundedLifecycleIntegrationTest.java). Its PM cases now use the funded-table lifecycle. The [migration table](README.md#funded-table-only-migration) identifies corresponding lifetime and receipt checks.

Process-local immutable login handle with a package-only constructor. ProfileService
issues it only after password verification. getProfile exposes immutable public
identity; credentials/passwords are absent. belongsTo compares issuer identity,
so another ProfileService cannot reuse it, even against the same catalog.

| ID | Methods | System/input state | Expected output | Implemented? |
| --- | --- | --- | --- | --- |
| LS-C01 | constructor; getProfile; belongsTo; login | Correct/wrong password; same/foreign service | Valid login yields exact stable identity; wrong password gives no handle; foreign issuer rejected | Yes - locally passing |
| LS-C04 (historical) | ownership through saveCompleted | Foreign/missing account | No durable changes | Original profile-match API. Funded receipt validation now covers account boundaries. |
| PM-C03 | ownership through startProfiles | Required account references | Non-null caller contract | Null-only case retired November 16 |

Covered by LifetimeStatisticsTest with injected hashing/storage, plus the real
funded lifecycle. Handles are process-local and a restart requires login.

Historical verification: full build 1,196 passing tests; Checkstyle/SpotBugs clean;
new/modified E02 component mutants all killed. See the existing
[quality record](https://github.com/nu-cs-sqe/cs380-software-quality-engineering-20262701-course-project-group-16/blob/8284ebeb6428b3f84c577bb6afa1ef72ba28323e/docs/quality.md#completed-lifetime-statistics--november-9-2026).
These are local results; commit/CI/review/merge gates are not marked complete.
