# Liftmas · backend candidate

The existing competition service and database serve both editions. Neither a normal start nor a test run against the isolated review database inserts anything into the live database. The opt-in `liftmas-setup` profile creates one competition, four divisions and two events together, with no athletes, credentials, assignments or scores. Re-running setup leaves the existing slug and organizer edits intact. A slug collision should be inspected before the first production start.

The event slug is `liftmas-2026`. Keep WOD codes `1` and `2` for this edition. The AMRAP uses total repetitions, 26 reps per round and whole-second round-two timing. An athlete below 52 reps has no applicable time. Equal applicable times share rank. A saved result at or above 52 with a lost time stays eligible for private review and requires organizer resolution before publication. No invented time or public placement is assigned for that private result.

## Heat scoring

Admin routes use `/api/admin/competitions/{competitionId}/events/{eventId}/categories/{categoryId}/heats/{heatId}/scores`. IDs come from the selected event's current assignments.

| Operation | Body | Effect |
| --- | --- | --- |
| PUT | `{"rows":[{"athleteId":12,"revision":null,"score":{"weightValue":75.5}}]}` | Save changed rows in one transaction, all private. A missing revision denotes an unentered score. |
| POST on `/publish` | `{"rows":[{"athleteId":12,"revision":73},{"athleteId":15,"revision":null}]}` | Review every current lane, recheck score revisions, validate and publish prepared scores together. Blank rows stay blank. An already published batch is a no-op. |

Each revision is the sequence ID of the latest audit entry. The existing validate, publish, lock, reject and reopen transitions retain their actors and history. A stale edit, rejected score, changed membership or failed validation aborts the transaction. Judges retain their assigned-lane endpoint. The full division is ranked independently of the publication batch. The public leaderboard, public profiles and athlete dashboard use only published or locked scores. Editing a published result requires explicit reopening. The existing reopen lifecycle withdraws that result until republished.

Generation uses the existing `POST /api/admin/events/{eventId}/heats/generate` operation, `EVENT_STANDINGS` and the Liftmas WOD 1 ID. Each category schedule can override capacity. Source rows without a rank block that division's requested generation. The operation lists the affected athletes and preserves all existing assignments and scores on conflict. Internal drafts, submissions, validations and published results are eligible source marks. Rejected scores are excluded. Check the private board before generating.

## Isolated review

See the frontend's `docs/liftmas-review.md` for PowerShell instructions and the competition-day and deployment guide. Use JDK 21. For a local-only executable with H2, run `.\mvnw.cmd -Plocal-review clean package`. Normal builds use `.\mvnw.cmd clean verify` and keep H2 test-scoped. The `review,liftmas-setup` profiles bind the API to loopback port 8186 and use a dedicated file-backed database under the launch directory. The local password comes from `LIFTMAS_REVIEW_PASSWORD`. This profile is exclusively for a local review process.


## Repeating the MySQL checks

The six Liftmas integration tests also run against MySQL 8.4. Use a disposable local MySQL instance on port 33316. Give the dedicated user `liftmas_test_runner` access only to a schema named `liftmas_disposable_test`. The tests create and drop their tables. Set `LIFTMAS_TEST_MYSQL_PASSWORD` to that user's password for this invocation and run `.\mvnw.cmd -Dtest=LiftmasOperationsIntegrationTest test`. Remove the environment variable afterward to return to the isolated H2 tests.
