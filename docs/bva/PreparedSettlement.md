# PreparedSettlement BVA

| ID | Methods | State/boundary | Expected | Status / evidence |
| --- | --- | --- | --- | --- |
| PS01 | save/isSaved/getHandCompletion | Prepared, unsaved, worker save, repeated save | No early session payment; immutable completion; one durable request after success | GREEN, AccountTableIntegrationTest.preparedSettlementSavesInBackgroundAndPublishesOnlyOnTheOwner |
| PS02 | SetupSession.prepareSettlement/publishSettlement | Unsaved token, pending restart/quit, already-published/stale token | Reject invalid publication/mutations; owner publishes saved result without I/O | GREEN, same case |
| PS03 | save | Failure before/after durable commit | Retain token for safe retry; no duplicate credit/statistics | GREEN, failedOrAmbiguousSavePreservesUnpaidStateAndRetryDoesNotDoubleCredit |

Worker tests use an injected fake store. The caller owns the session and supplies
the storage and owner executors for the asynchronous path. The desktop launcher
drains accepted storage work before shutting down the owner.

The worker/publication case also verifies the pending completion preview and
rejects a saved token from another session, plus profile/table restarts during
a pending save. Funded tables are the supported entry point.

After publication and continuation, the next bot turn's revision must exceed the
previous hand's accepted-decision count; a paid hand cannot reset session revisions.

The recorded pending-save RED/GREEN cases exercised earlier session entry
points and concealment after a mutation was rejected. Current funded-table
coverage checks privacy, blocked or retryable settlement, and replay boundaries.
[Funded payment tests](../../src/test/java/application/AccountTableIntegrationTest.java) ·
[Desktop lifecycle tests](../../src/test/java/desktop/DesktopTableLifecycleIntegrationTest.java)
