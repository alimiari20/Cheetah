# Match controls verification

Scope covers the three features in [the workflow guide](BONUS_MATCHES.md) on local `test-2`, based on `4efd901`. Transfer, tournaments and voice control await a separate review. No existing test was edited.

**Outcome.** All 24 added JUnit cases passed. The sole JUnit failure on the final source also failed before edits. All 23 standalone suites passed on the final source. No baseline failure was waived or removed.

At baseline, HEAD, origin/main and GitHub main matched. At the closing read-only comparison, main had advanced six commits to `77ff4fd`. The incoming changes affected CI, pom.xml and additional tests. No incoming path overlapped the local changes. These runs cover the original test-2 checkout and local work only. No merge was performed.

## Execution

Windows desktop, Java 21.0.7 runtime, javac 22.0.1 with `--release 17 -encoding UTF-8`. Java 17 runtime execution was not verified. Maven and Ant were unavailable on PATH. The runs used JUnit Platform Launcher 1.11.4 with Jupiter 5.11.4 from the local Maven cache, the existing dist libraries and question model, and pre-existing target/classes resources. Newly compiled classes were first on the classpath. The standalone and Jupiter trees each define model.SurpriseFixture, so they were compiled to separate temporary outputs. Each standalone entry point listed under the test targets in build.xml ran in its own JVM. Test data used temporary user.home directories. Windows Preferences uses the Windows registry independently of user.home. The preference round-trip test used its own temporary node.

The sandbox baseline encountered Windows ACL and registry errors. It recorded 1,886 successful and 326 failed JUnit tests, zero skipped or aborted. Of 23 standalone suites, 17 passed, five failed and the blocked question editor process was stopped at its error dialog. These results are separate from the comparable desktop runs. No authentication or permission checks were relaxed.

## Runs

Each run's local evidence is under `%TEMP%\cheetah-lana-<run>\junit.log`. For standalone runs, `results` lists exit codes and each main class has a separate log. Temporary logs are machine-local and may expire. Counts overlap across runs and should not be added.

| Run | Scope | PASS | FAIL | SKIPPED | Aborted |
|---|---|---:|---:|---:|---:|
| baseline3 | Unchanged JUnit | 2211 | 1 | 0 | 0 |
| baseline3 | Unchanged standalone suites | 23 | 0 | 0 | 0 |
| auditClean | Unchanged Hebrew screen audit, fresh profile | 8 | 1 | 0 | 0 |
| rematch | Initial targeted tests | 90 | 1 | 0 | 0 |
| rematch2 | Corrected starter-order expectation | 91 | 0 | 0 | 0 |
| privacy | Question, accessibility and language tests | 70 | 0 | 0 | 0 |
| queue | Queue, setup, idle and layout tests | 87 | 0 | 0 | 0 |
| combined1 | Queue assignment, cancellation and retry | 40 | 0 | 0 | 0 |
| combined2 | Added end-screen and preference checks | 42 | 0 | 0 | 0 |
| modes | Added cooperative and persisted team rematches | 44 | 0 | 0 | 0 |
| review | First combined regression, JUnit | 2229 | 2 | 0 | 0 |
| review | First combined regression, standalone | 22 | 1 | 0 | 0 |
| allJunit | Added AI and failed team submission tests before sidebar fix | 2234 | 2 | 0 | 0 |
| sidebar | Corrected privacy setting placement | 94 | 0 | 0 | 0 |
| finalReview | JUnit after sidebar fix, before rematch availability fix | 2235 | 1 | 0 | 0 |
| finalReview | Standalone from the same intermediate compilation | 22 | 1 | 0 | 0 |
| junitVerified | Final JUnit, including all 24 additional cases | 2235 | 1 | 0 | 0 |
| releaseCheck | Final standalone suites | 23 | 0 | 0 | 0 |

The first new rematch test expected the original first seat to lead. GameEngine rotates seats to the winner of the first-player roll. The test now checks the retained setup, exact deterministic rotated names and colors, and both name-to-color associations.

Two implementation regressions were found before acceptance. The original sidebar contract allowed one switch per registered accessibility option plus Dark Mode. Privacy now lives under the regular setup preview and in Ludo 13 settings. ContinuousGameIntegrationTests also opens a completed game without a setup configuration. The result screen now offers Rematch only for a completed session with retained configuration. The existing two result actions remain available in either case. Only junitVerified and releaseCheck were compiled with both corrections. Earlier runs are diagnostic evidence.

## Traceability

Paths below are relative to src. Test IDs refer to classes in test-junit unless otherwise indicated. PASS covers only the stated observation.

| ID | Feature | Implementation file | Test ID | Expected | Actual | Status | Evidence |
|---|---|---|---|---|---|---|---|
| R01 | Regular rematch | controller/GameController.java, view/GameFrame.java | SmartRematchTest.resultButtonStartsOnceAndKeepsReplayAndWaitingList | Start once with original controllers | Repeated click and stale request preserved one result and replay | PASS | combined2 |
| R02 | Canceled opening | controller/GameController.java | SmartRematchTest.staleAndCancelledStartsCannotReplaceTheSession | Keep old session until successful roll | Cancellation preserved identity, retry started turn one with cleared dice and bonuses | PASS | modes |
| R03 | Cooperative mode | controller/GameController.java | SmartRematchTest.staleAndCancelledStartsCannotReplaceTheSession | Fresh hunt with all lives | Distinct hunt, full lives and preserved seats | PASS | modes |
| R04 | Ludo 13 | view/D13Mode.java | BonusWorkflowTest.teamStartConsumesOnlyConfirmedNamesAndRematchResetsRotation | New ID and rotation, same teams | Two SQLite saves restored with unchanged configuration and full new rotation | PASS | modes |
| R05 | Original setup flow | view/GameFrame.java | FourPlayerDesktopCompletionTest | Play Again still opens setup | Original completion workflow passed | PASS | rematch2 |
| R07 | Result actions | view/GameFrame.java, controller/GameController.java | model.ContinuousGameIntegrationTests in test/ | Results remain usable without a retained setup | Both continuous gameplay and replay cases passed with the original actions | PASS | releaseCheck/model.ContinuousGameIntegrationTests.log |
| R08 | Real result action | view/GameFrame.java, controller/GameController.java | SmartRematchTest.resultButtonStartsOnceAndKeepsReplayAndWaitingList | Configured result offers Rematch | Button remained available and functional after the availability guard | PASS | junitVerified |
| R06 | Timing and recovery | controller/GameController.java | TurnTimerScopeTest, HistoryWriteRecoveryTest | Keep existing timer and save safeguards | Targeted existing tests passed | PASS | rematch2 |
| P01 | Concealed selection | view/QuestionDialog.java | PrivacyModeTest.changeThenConfirmDisplayedIndex | No submission when empty, change selection before confirming | Real dialog preserved displayed index 2 and revealed feedback in both languages | PASS | privacy |
| P02 | Keyboard and assistive state | view/QuestionDialog.java | PrivacyModeTest.keyboardSelectionRemainsAccessibleAndVisuallyNeutral | Same icon with accessible selected state | Keyboard actions moved CHECKED state while indicators matched | PASS | privacy |
| P03 | Preference | view/FamilySettings.java, view/SetupPage.java | PrivacyModeTest.isolatedSettingsRoundTrip | Default off and stored opt-in | Fresh node loaded false, then reloaded true | PASS | combined2 |
| P04 | Shuffled answers | view/QuestionDialog.java, model/QuestionBank.java | QuestionAnswerOrderTest, QuestionSubmissionSecurityTest | Preserve mapping and validation | Existing ordering and submission tests passed | PASS | privacy |
| P05 | AI | view/QuestionDialog.java | PrivacyModeTest.computerUsesItsOwnDisplayedChoice | Automatic choice unaffected | Both correct and incorrect automatic responses returned their supplied index | PASS | sidebar |
| P06 | Team answers | view/QuestionDialog.java | PrivacyModeTest.teamFeedbackWaitsForSaveAndFailedSaveReturnsNoAnswer | One submission and feedback only on success | Duplicate blocked, failure returned no answer | PASS | sidebar |
| P07 | Setup control | view/SetupPage.java | BonusWorkflowTest.queueConfirmationCancellationAndStart | Reflect privacy setting and describe limitation | Both languages exposed the selected state and accessible description | PASS | sidebar |
| U03 | Existing accessibility | view/SetupPage.java | VisualAccessibilityTest.theSidebarHasAControlForEverySettingAndResetShowsAtOnce | Existing switch count preserved | Failed in review, passed after moving privacy to setup | PASS | sidebar |
| Q01 | Validation | model/PlayerQueue.java | PlayerQueueTest.invalid, boundariesAndDuplicateNames | Reject invalid and duplicate names | Blank, control, oversized, seated and repeated names rejected | PASS | queue |
| Q02 | Ordering | model/PlayerQueue.java | PlayerQueueTest.cancellationReorderAndCommit | Reject invalid moves, keep unrelated entries | Order, bounds, repeated removal and commit checked | PASS | queue |
| Q03 | Concurrency | model/PlayerQueue.java | PlayerQueueTest.concurrentRegistration | One entry for concurrent identical requests | Exactly one accepted out of twelve | PASS | queue |
| Q04 | Assignment | view/PlayerQueuePanel.java, view/SetupPage.java | BonusWorkflowTest.queueConfirmationCancellationAndStart | Explicit seat choice and consumption after successful start | Canceled roll retained entry, successful retry consumed it | PASS | combined1 |
| Q05 | Team queue | view/D13MatchSetup.java, view/D13Mode.java | BonusWorkflowTest.teamStartConsumesOnlyConfirmedNamesAndRematchResetsRotation | Keep unseated names across save and restart | Only roster member consumed | PASS | modes |
| X01 | Rematch and queue | view/GameFrame.java | SmartRematchTest.resultButtonStartsOnceAndKeepsReplayAndWaitingList | Waiting player stays queued | Same name remained after rematch | PASS | combined2 |
| X02 | Privacy and setup | view/SetupPage.java, view/FamilySettings.java | BonusWorkflowTest.queueConfirmationCancellationAndStart | Privacy survives cancellation and start | Enabled in both variants after retry | PASS | combined1 |
| U01 | Language and theme | view/HebrewMessages.java, view/PlayerQueuePanel.java | BonusWorkflowTest.queueConfirmationCancellationAndStart | Usable English/light and Hebrew/dark setup | Completed at requested 1100×740 and 1280×850 frame sizes | PASS | combined1 |
| U02 | Text scaling | view/PlayerQueuePanel.java | QueuePreview, local rendering probe | Inspect English 100% and Hebrew 175% | RTL layout mirrored. Lower guidance requires vertical scrolling at 175% | PASS | review/en.png and review/he.png |
| U04 | Revised setup | view/SetupPage.java | QueuePreview, local setup rendering probe | Check privacy and waiting list placement | Both controls readable at 1180×800 in English 100% and Hebrew 175%. Large text uses vertical scrolling | PASS | finalReview/en.png and finalReview/he.png |
| B01 | Existing Hebrew audit | view/Dialogs.java | HebrewScreenAuditTest.fileChoosersAreHebrew | No English UI strings | Audit reports .cheetah-ludo directory name in both file lists | FAIL | baseline3, auditClean and junitVerified |
| G01 | Accessibility | view/QuestionDialog.java | Manual screen reader and hardware keyboard | Verify spoken output on target devices | No physical assistive-device session | NOT TESTED | Keyboard actions and accessible state covered by P02 |
| G02 | Recovery | controller/GameController.java, view/D13Mode.java | Fault injection at every callback | Every shutdown, pending effect and storage failure combination | No exhaustive fault or cross-product run | NOT TESTED | Partial coverage R02, R04, R06 |
| G03 | Layout | view/GameFrame.java, view/PlayerQueuePanel.java | All display configurations | No overlap on all devices and scale factors | Only sampled sizes and themes inspected | NOT TESTED | U01, U02 |
| G04 | Deferred features | Outside current scope | Transfer, tournament, voice | Await next approval | No implementation in this review | NOT TESTED | Scope decision |

## Suggested manual commits

1. Rematch lifecycle and team rotation with SmartRematchTest.
2. Answer indicator privacy, preference and bilingual controls with PrivacyModeTest.
3. Queue model, setup, pause and startup integration with PlayerQueueTest and BonusWorkflowTest.
4. Workflow guide and verification record.

GameFrame, GameController, D13Mode and HebrewMessages contain changes for more than one group. Review individual hunks when staging.
