# SqliteProfileRepository BVA

The final funded regression
[`anIgnoredProfileUpdateRollsBackTheFundedPayment`](../../src/test/java/persistence/SqliteHandSettlementTest.java)
uses real SQLite. If a trigger ignores a profile update, balances and lifetime
statistics remain unchanged and the hand leaves no chip-history rows or receipt.
After the trigger is removed, retries of the identical hand keep one receipt and
one balance, statistics and history update per account.

The historical profile-match suite named below became [FundedLifecycleIntegrationTest](../../src/test/java/application/FundedLifecycleIntegrationTest.java). Its PM cases now use the funded-table lifecycle. The [migration table](README.md#funded-table-only-migration) identifies corresponding lifetime and receipt checks.

Tests use the real JDBC driver and isolated JUnit data directories. Registration
inserts one row within a transaction. SQLite rejects duplicate profile IDs
without updating the existing row.

| ID | Methods / boundary | Input or state | Expected outcome |
| --- | --- | --- | --- |
| SQL-C01 | Constructor, insert, load | Fresh data directory with spaces and URI characters; new name with apostrophe | Constructor performs no I/O. Registration survives reopen; one account, empty completed history, 2,000 chips, immutable load result. |
| SQL-C02 | load, save; existing ProfileService.login | Version-3 catalog with existing password, Unicode name and one completed hand | Preserve ID, name, salt, hash, counters and hand IDs; original password authenticates and the wrong password does not. Original file stays byte-for-byte unchanged. |
| SQL-C03 | load after reopen | Imported account has two completed hands and zero balance; legacy file still exists | Reopen returns one account with both completed hands and zero chips. No re-import or second grant. |
| SQL-C04 | load; initial import transaction | Version-2 catalog missing required fields; correct the catalog and retry | IOException preserves source and leaves import retryable. Valid v2 account receives 2,000 chips with empty completed history. |
| SQL-C05 | save | Two row updates; SQLite aborts the second | IOException; earlier update rolls back, preserving the previous balance and statistics. |
| SQL-C06 | save | Duplicate IDs in one request before first open | Reject duplicates without creating the database. |
| SQL-C07 | load | Invalid counter text or missing external statistics column value | IOException; no fallback or reset; original account remains readable after restoring valid data. |
| SQL-C08 | load | Invalid SQLite file with a valid legacy catalog also present | IOException; both files retain their contents. |
| SQL-C09 | load, save | Empty database marked with unsupported version 99 | Refuse to initialize on read or write. Once reset to the supported fresh state in the fixture, it still contains no accounts. |
| SQL-C10 | insert | Second repository tries to register the same ID | Reject the duplicate; one profile retains its name and 2,150 chips. |
| SQL-C11 | ProfileService.create; insert; TableAccountStore.save | Another repository saves a +150/−150 hand during registration, then retries that settlement | Keep balances of 2,150 and 1,850, one completed hand each and one matching ledger entry. The new account can sign in and starts with 2,000 chips. |
| SQL-C12 | ProfileService.saveCompleted; mergeCompletedHands | A second repository pays a +150 hand before the legacy statistics write, then the legacy write is retried | Reopen with 2,150 chips, both completed hand IDs, and one matching ledger entry. |
| SQL-C13 | mergeCompletedHands | Two profiles receive the same completed hand twice, with triggers protecting balances and detecting retry writes | Preserve both balances and add the hand once per profile. |
| SQL-C14 | mergeCompletedHands | SQLite ignores the second of two account updates | Report the failed update and roll back the first update. |

`ProfiledMatchIntegrationTest` verifies that completed settlement and restart
preserve a zero balance while advancing lifetime statistics. UI-AC03 uses SQLite
in both locales to verify registration, sign-in, settlement and reopen.

`SqliteProfileRepositoryTest.rejectsRegistrationWithAnExistingIdAndKeepsTheSavedProfile`
covers SQL-C10. For SQL-C11,
`SqliteHandSettlementTest.registeringWhileAnotherRepositorySettlesPreservesThePaidHand`
commits the hand during password hashing to reproduce the order deterministically.
It failed on the old code with 2,000 chips instead of 2,150 before the insert change.
It passed after the change. The full build passed 1,762 tests, and PIT killed
all 13 mutants in registration and the shared SQL binding methods.

`ProfiledMatchIntegrationTest.legacyStatisticsPreserveAHandPaidAfterTheInitialRead`
was the historical SQL-C12 test of the retired statistics-only write API. The
original save reproduced the stale 2,000-chip balance.
`SqliteHandSettlementTest` covers SQL-C13 and SQL-C14 with the real database.

<a id="w8-e03-storage-handoff-and-profile-history"></a>

## W8-E03 storage, handoff and profile history checkpoint

These rows preserve the Week 8 API and scenarios. The funded opening now uses
`startSeatedTable`. Swing rows UI-H01–04 are historical. Current user-facing
coverage is in the [Electron walkthroughs](../../desktop/e2e/room.test.mjs).

| ID | Methods / types | State or boundary | Expected outcome |
| --- | --- | --- | --- |
| SQL-H01 | TableAccountStore.save; SqliteProfileRepository.loadChipHistory; SqliteChipLedger | Two accounts, positive/negative/zero changes, repeated hand and two sessions | Update each account and statistics once; retain timestamp, type, IDs, resulting balance and signed session net. Reopen shows the same private history in reverse settlement order. |
| SQL-H02 | save | Failure on the second history row; retry twice | No account, marker or event commits on failure. Retry commits both accounts exactly once. |
| SQL-H03 | HandCompletion; save | Unknown account, debit beyond balance, overflow, or already recorded statistics without a ledger marker | Reject before payment; no changes. Exact debit to zero succeeds. |
| SQL-H04 | load, save | Existing version 1 database with saved accounts | Upgrade preserves balances and starts with empty history. The next ledger settlement persists normally. |
| SQL-H05 | ProfileService.getOverview; ProfileOverview | Two signed-in accounts and a handle from another service | Return a read-only view of only the caller's account and reject the foreign handle. |
| SQL-H06 | loadChipHistory | Malformed saved timestamp | Storage error; the saved balance and statistics are not reset. |
| SQL-H07 | HandReceipt; save; getBalances | Blank IDs, empty changes, mismatched profile or statistics ID, missing balance | Reject the invalid request; preserve the database. Empty balance query returns an empty map. |
| SQL-H08 | save | A database trigger tries to delete an account as its history is saved | Foreign key enforcement rejects an orphaned event; both accounts and their histories remain unchanged. |
| SQL-H09 | upgradeSchema; save | Version 2 contains existing history without a receipt | Preserve history, reject unverifiable replay, and permit a later hand. |
| SQL-H10 | startTable; save; publishSettlement | Real two-human hand, reopen, identical retry, changed retry, stale opening balance | Publish only after save, persist each human once and reject conflicting or stale data. |
| SQL-H11 | startTableWithLoadedBalances | 400 and 399 saved chips; explicit buy-in of 450 or 501 against 500; a store that rejects owner-thread reads | Accept 400 or 450, reject underfunded or unaffordable amounts without replacing the hand, and make no balance read on the session owner. |
| SQL-H12 | HandReceipt; save | Change one session, account, bot, balance, stack or statistics field on retry; reorder identical accounts | Reject changes; reordered identical payload succeeds without another credit. |
| SQL-H13 | save | Six or seven accounts, invalid starting/ending stacks, or an insert that records no hand marker | Enforce the account and stack bounds; never update balances without a hand marker. |
| UI-H01 | Profiles chip history | Before sign-in, after sign-in, after roster removal; English and Chinese | No history before sign-in or after removal. Signed-in account sees its balance and read-only localized changes. |
| UI-H02 | Start, Settle, Top up, Leave table, End table, Chip recovery | Real funded Swing session with a paused save and a lost commit acknowledgement, both locales | Store access stays off Swing. Buy-in, table and recovery controls stay disabled while saving. Retry pays once. Top-up and closure update table chips and available funds, with no new durable credit. The last human's departure disables Next hand. |
| UI-H03 | Funded start and account summary | Two signed-in accounts choose 400 and 1,500; switch profiles, locale and handoff viewer; settle after a blind loss | Keep each choice with its account. Conceal cards at start and during handoff. Show the resulting 10-chip loss with updated reserved and available amounts. |
| UI-H04 | Funded start with an existing hand | 399, one chip above balance, overflow, nonnumeric input and an empty choice | Reject invalid choices, preserve the previous hand and hide private cards. An empty choice restores the default. |

SqliteHandSettlementTest uses the real database with an injected clock.
SqliteTableIntegrationTest composes the game's settlement with SQLite. The Swing
tests also exercise a storage adapter that simulates a lost commit reply.
