# Team Cheetah | Iteration 3 | Lana Ghawi

## Personal verification record

16 December 2026. Baseline test-2 at 41dc487 plus the four source and test groups listed below. References use the updated Ludo SRS, the team SDP, the personal Iteration 3 allocation and Exercise 6. The evidence concerns the integrated Windows build. Shared features are listed at the integration boundary. Ali owns CSV implementation and duplicate detector unit testing. The scope here includes CSV tests, duplicate detection and its Save integration.

JUnit found, started and passed 1,417 executions across 235 successful containers. No failures, skips or aborts. The baseline of 1,413 already included 19 visibility and duplicate executions. Two editor cases and two QuestionBank cases account for the difference. The four new tests and the 180 focused executions are subsets of the final suite. Ant test-all passed. Java 21 compiled for release 17. Temurin 21 ran the packaged checks. Maven package succeeded with tests skipped for packaging after the independent full run.

## Product requirements and integration results

The evidence column records the observed outcome. Class names refer to src, test-junit or the standalone programs under test. The numbered gameplay table below supplies the detailed question-effect observations.

| ID | Requirement and implementation | Test and documentation evidence | Status |
|---|---|---|---|
| US9 / 3.2.5.3.1 | GameEngine and GameController select by square color | US9AcceptanceTest and gameplay 24. Medium on Hard in BB-LG-01 | COMPLETE AND VERIFIED |
| 3.2.5.3.2 | QuestionBank.next and nextForPlay, QuestionTranslation.inOrder. Four options, one key, per-level draw cycle | WB-LG-01 and WB-LG-02, QB-07 to QB-14, QuestionAnswerOrderTest. Correct text and key survive presentation | COMPLETE AND VERIFIED |
| 3.2.5.3.3 | GameSession.submitAnswer and pending question ownership | QuestionSubmissionSecurityTest and gameplay 19-22 reject unauthorized, duplicate and invalid submissions | COMPLETE AND VERIFIED |
| 3.2.5.3.4 | GameEngine.applyPendingQuestion applies signed displacement | Gameplay 1-6 and both BB cases passed | COMPLETE AND VERIFIED |
| 3.2.5.3.5 | GameEngine clamps backward movement | BB-LG-02 and gameplay 7-8. Index 2 to 0 on track | COMPLETE AND VERIFIED |
| 3.2.5.3.6 / 3.2.4 | Board movement, capture, protection, blocking and exact finish | Gameplay 9-15, QuestionDoubleBlockRegressionTest and staged gate results | COMPLETE AND VERIFIED |
| 3.2.5.3.7 | Engine, session and controller resolve chained effects | Gameplay 16-18, QuestionFlowObserverTest, CoreEffectPersistenceTest | COMPLETE AND VERIFIED |
| 3.2.5.3.8 / 3.2.7 | Controller, timer, question dialog and extra rolls | Gameplay 23-26 and TurnTimerScopeTest. Answering remains untimed | COMPLETE AND VERIFIED |
| US14 / 3.2.9.3.1 | Admin session and controller guards on open and write | AdminAuthorizationLifetimeTest, AdminOperationGuardTest, AliAdminAuthServiceTest and packaged AdminSetupWorkflowTests. Replacement and expired rights checked | COMPLETE AND VERIFIED |
| 3.2.9.3.2 | GameController, editor selection and repository CRUD | QuestionEditWorkflowTest, 27 executions. Filtered ID, cancel, edit, add, delete and stale reload paths passed | COMPLETE AND VERIFIED |
| 3.2.9.3.3 | Question, QuestionTranslation and QuestionWorkbook validate shape and key | QuestionEditValidationTest and BundledQuestionTranslationsTest. Four distinct choices per language and valid key | COMPLETE AND VERIFIED |
| 3.2.9.3.4 | QuestionRepository validates minimum and level coverage | QuestionBankIntegrityTest and failed-delete fixture preserved 30 rows and draft | COMPLETE AND VERIFIED |
| 3.2.9.3.5 / LG-01 | QuestionRepository.validate checks visibility at writes. validateStoredQuestions retains authentic legacy reads | QuestionAnswerVisibilityTest, 15 executions, plus editor draft test. Invalid writes preserved workbook, backup and database | COMPLETE AND VERIFIED |
| LG-02 / duplicate bonus | Controller checks both language projections, retains self-exclusion and exact priority | Three offline workflow cases, QuestionSaveWithoutModelTest and packaged semantic editor. A translated exact match outranked a primary semantic match. Model sample cosine 0.877042 | COMPLETE AND VERIFIED |
| 3.2.9.3.6 | Controller creates a new bank for a new match | editsApplyToTheNextMatchWithoutChangingTheActiveBank passed | COMPLETE AND VERIFIED |
| 3.2.9.3.7 | QuestionFileProtection, workbook authentication, admin access and file permissions | QuestionFileSecurityTest, QuestionFileHardeningTest and authorization tests passed. HMAC establishes integrity. Owner access controls restrict files. Neither provides secrecy against the machine owner reading bundled content | COMPLETE AND VERIFIED |
| 3.2.9.3.8 | QuestionRepository, QuestionWorkbookStore and SQLite persistence | QuestionWorkbookIntegrityTest, QuestionWorkbookJournalTest, QuestionWorkbookRecoveryTest and QuestionRecoverySaveTest. Failure, interruption and restart verified | COMPLETE AND VERIFIED |
| PR-01 / BUG-ADM-01 and 02 | On successful deletion the controller snapshots the committed list and calls reloadQuestionForReview for the absent ID | Local deletion failed on the original code with Q001 retained. After repair, empty selection, blank bilingual draft, 39 rows after two saves. External decline, close, accept and retry passed. Failed writes preserve drafts | COMPLETE AND VERIFIED |
| US13 / 3.2.8.3.1-4 | HistoryRepository, completion controller, CSV and History view | HistoryCsvTest (63), HistoryWriteRecoveryTest, UnfinishedMatchExitTest, HistoryAndDeleteScreenTest and ReplayFileTest. Ranked output, template columns including 4rd_place_name, Unicode quoting, IDs, export, retry and incomplete-game protection | COMPLETE AND VERIFIED |
| LG-04 / LG-05 | Shared terminal effects and completion dialog integration | TerminalEffectRegressionTest 20 and CompletionDialogRegressionTest 35 passed on the integrated source | COMPLETE AND VERIFIED |
| US11 / US15 | Setup, board, turn, dice strategy, movement, capture, end ranking and observer delivery | GameSetupTurnTest, ObserverDeliveryRegressionTest and two packaged ContinuousGameIntegrationTests completed with saved history | COMPLETE AND VERIFIED |
| US15 / bonuses | AI, theme, language, tutorial, replay and timer integration | AiDialogDecisionTests, AiLateCallbackTests, BilingualGameplaySwingTest, BilingualAdminSwingTest, TutorialTest, ReplayFileTest, IdleTimerTest and continuous games passed in their tested configurations | COMPLETE AND VERIFIED |
| Exercise 6 section 5 | src/data/questions_Cheetah.xlsx and bundled translations via application startup | 40 questions, 13 Easy, 14 Medium, 13 Hard, 160 choices, 40 translations. All stored keys at slot 0. Both languages followed each permutation. No exact or semantic candidates flagged. SQLite JDBC 3.49.1.0 integrity OK. Primary, authenticated backup and SQL agreed on both opens | COMPLETE AND VERIFIED |
| Exercise 6 section 5 authorship | Team question contributions and originality | Course topic checks passed. The final bank alone cannot establish personal authorship or comparison against other groups and previous years | MANUAL VERIFICATION REQUIRED |
| Exercise 6 section 2.a / PR-06 | Annotated code and normal-flow graphs | WB-LG-01_Lana_Ghawi.pdf covers 6/6 transitions. WB-LG-02_Lana_Ghawi.pdf includes inOrder and covers 6/8. Both scoped complexities are 2 | COMPLETE AND VERIFIED |
| Exercise 6 section 2.b | Input partitions, expected and actual outcomes | BB-LG-01_Lana_Ghawi.pdf and BB-LG-02_Lana_Ghawi.pdf. Seeds 0 and 58. Wrong is a valid choice | COMPLETE AND VERIFIED |
| Exercise 6 section 2.c | test-junit/model/QuestionBankTest.java | QuestionBankTestResults.pdf. Original 12 plus QB-13 and QB-14 passed. A mutant retaining the stored index survived the first 12 and failed QB-13 with 1 instead of 0 | COMPLETE AND VERIFIED |
| US15 / US16 local distribution | build.xml assemble-jar, pom.xml, dist and launch scripts | Ant and Maven package, board sizes 15/17/19, main manifest, ten libraries and adjacent model. Windows app image passed two checks. Use the entire portable distribution | COMPLETE AND VERIFIED |
| R8 | Additional physical computer and platform evidence | See handoff below. No macOS execution or second physical machine is certified here | MANUAL VERIFICATION REQUIRED |
| R7 | Reviewed PR, merge, final main and post-merge checks | Local main and test-2 shared the base. The working changes await manual commits and review. Repeat integration checks on the merged revision | MANUAL VERIFICATION REQUIRED |
| Exercise 6 team submission | Team test file, system report, Scrum record and project submission | Personal sections supplied below. Team compilation and acceptance remain with the team | MANUAL VERIFICATION REQUIRED |
| LG-03 and requested peer review exclusion | SQLite cache policy and Raghad Tarabeh review | No work performed in this scope | EXCLUDED BY USER |

## Static analysis and verification limits

The controller owns editor snapshots and session checks. The view handles form clearing and selection. The repository enforces data validity before persistence. The model supplies the presentation order, answer resolution and events. No changes to the movement strategy, surprise commands, observer dispatch or QuestionBank production code were necessary. Review included missing inputs, invalid indices, null translations, empty pools, stale snapshots, asynchronous callbacks, cancellation, retry and write interruption. The correction is restricted to the successful local deletion branch. Invalid input does not normalize away meaningful marks in valid text.

The application path loads the 40-row workbook. The older TSV fixture belongs to a different loading path. Automated similarity and key checks do not certify authorship or linguistic quality. The logs include a no-provider SLF4J warning. The standalone administrator test was also run with the SQLite driver to check the database path explicitly.

## Gameplay evidence


All 26 scoped checks passed. R = QuestionRulesTest, F = QuestionFlowObserverTest, D = QuestionDoubleBlockRegressionTest, S = QuestionSubmissionSecurityTest and T = TerminalEffectRegressionTest. E and G denote supplementary release checks. E staged pieces before generated question cells and used real moves and shuffled presentations. G staged the home gate at seed 19. Searches over seeds 0 through 149 found no natural home fixture and count as no test. The continuous packaged games were separate from these staged checks. Abbreviated clause numbers refer to 3.2.5.3 unless qualified.

| # | SRS | Exercise and expected result | Passing evidence |
|---|---|---|---|
| 1 | 3.2.5.3.4 | Easy correct +1 | R.correctAnswerMovesForwardByQuestionLevel, F.answerMovesByTheDifficultyReward, E Medium board seed 0 index 21 to 22 |
| 2 | .4 | Medium correct +2 | R and F as above, E Hard seed 0 index 31 to 33 |
| 3 | .4 | Hard correct +3 | R and F as above, E Medium seed 0 index 20 to 23 |
| 4 | .4 | Easy incorrect -1 | R.wrongAnswerMovesBackwardByQuestionLevel and F.answerMovesByTheDifficultyReward verify explicit displacement |
| 5 | .4 | Medium incorrect -2 | Same R and F, E Hard seed 0 index 31 to 29 |
| 6 | .4 | Hard incorrect -3 | Same R and F, E Medium seed 0 index 20 to 17 |
| 7 | .5 | Insufficient room going backward clamps to own start | R.wrongAnswerStopsOnTheStartSquare and D.incorrectHardAnswerNearStartStopsOnProtectedStart, three board variants |
| 8 | .5 | Wrong answer alone never returns mover to castle | Same start fixture checks track state. Prior TwoBB.log Hard seed 58 index 2 to 0 TRACK. A later surprise can independently return a piece. |
| 9 | .6 and 3.2.4.3.12 | Move onto one unprotected opponent after correct answer | RouteInteractionRegressionTest.capturesAcrossEveryOrderedColorPair, E capture+ Medium and Hard seed 0, victim CASTLE |
| 10 | .6 and 3.2.4.3.12 | Capture also occurs after wrong answer | E capture- Medium and Hard seed 0, destinations 17 and 29, victim CASTLE |
| 11 | .6 and 3.2.4.3.11 | Coexist with protected opponents | E seeds 0/1, both directions, surprise/star/start, opposing piece remained on target. D also covers protected partial movement. |
| 12 | .6 | Opposing blocks prevent entry or passage, preserving permitted displacement | D.questionMovementRespectsBlocksAndPreservesTheEarnedRoll, 54 board/direction/collision cases, F.blockedCorrectAnswerDoesNotOpenAnotherQuestion |
| 13 | .6 and 3.2.4.3.8 | Cross into own home path, require exact final entry, reject overshoot | G nine staged cases with actual dice, arrival, shuffled question and submission. Gate minus one plus three reached HOME. Three spaces left finished. Two left stayed HOME at original index. ForcedExactFinishTest.correctAnswerIsRecordedWithoutAnOversizedArrivalOrBonusChange also passed. |
| 14 | 3.2.4.3.13 | Capture before presentation | F.captureAnimationFinishesBeforeQuestionDialogOpens and MovementIntegrityRegressionTest.wrongAnswerDoesNotRestoreAlreadyCapturedOpponent, seed 19 |
| 15 | 3.2.4.3.13 | Earlier capture persists after incorrect answer | Same MovementIntegrityRegressionTest checks victim state and castle slot before and after, Medium and Hard |
| 16 | 3.2.5.3.7 | A question landing on another question activates it immediately | F.questionToQuestionPublishesBothAnswersBeforeTurnCompletes, two answers before turn handoff |
| 17 | .7 | Question landing triggers surprise | F.controllerChainsQuestionAndSurpriseLandings plus T.answerReachesSurpriseButOnlyDirectFinishEndsGame |
| 18 | .7 | Question to surprise to question requires fresh answer | T.surpriseReturnsToQuestionAndRequiresAFreshAnswer, Medium seed 17 and Hard seed 23, backward three, early completion refused, second token distinct |
| 19 | .3 and .4 | Apply once despite repeated submission | S.rejectsResubmissionAndAppliesOnlyTheAuthoritativeAnswerOnce and E repeated submit rejection |
| 20 | .3 | Only current or authorized effect owner can open/resolve | S.difficultyComesFromTheLandingSquareAndOpponentEffectsRequireAuthorization, F.forcedQuestionUsesTheOwnersControlAndHumansCanWait. Shared-screen physical identity is outside the model. |
| 21 | .3 | Refuse missing, stale or cancelled challenge | S.rejectsUnknownStaleAndOutOfRangeSubmissionsWithoutPublishing, S.cancelledOrMovedAwayChallengeDoesNotAuthorizeMovement, E null pending token |
| 22 | .2 and .3 | Reject option indices -1 and 4, allow subsequent legitimate submission | E all eight generated cases and S.rejectsUnknownStaleAndOutOfRangeSubmissionsWithoutPublishing |
| 23 | .4 and turn rules | Preserve owner and earned rolls through resolution unless an independent effect consumes them | E verifies current player, D 54 cases, F.aiQuestionMovementIntoLoseNextTurnConsumesTheSixBonus |
| 24 | .1 and .2 | Green Easy, yellow Medium, red Hard regardless of board level | E derives expected level from actual cell color before calling engine. Medium and Hard boards each exercised different-level questions. Easy has no natural question squares under 3.2.2.3.2. |
| 25 | .8 | Human question stays answerable despite normal turn deadline | F.questionDeadlineCallbacksCannotAdvanceOrRecordTheAnswerTwice at 29999, 30000 and 30001 ms for both outcomes, plus four F.forcedQuestionUsesTheOwnersControlAndHumansCanWait cases. Simulated callbacks, no indefinite wall-clock run. |
| 26 | .1-.8 | Human and AI use the same owner, answer and displacement rules | F.questionDeadlineCallbacksCannotAdvanceOrRecordTheAnswerTwice, F.forcedQuestionUsesTheOwnersControlAndHumansCanWait and standalone AiDialogDecisionTests.question lines 150-160 check all AI levels on Hard with Medium questions, both outcomes. GameController.resolveSpecial maps the AI index before both paths call applyPendingQuestion. |

## Release and submission handoff

**System report contribution.** Start the extracted distribution using RUN_ON_WINDOWS.bat or RUN_ON_MAC.command with Java 17 or later. Keep dist/lib and dist/model alongside the JAR. For a local check run `java -jar dist/CheetahLudo.jar --check`. The normal launcher opens the menu. Choose players, colors, difficulty and turn order. On a question square the active player chooses one displayed answer. The board shows the resulting movement and any follow-up effect. Administrators authenticate before editing the bank. Confirming changes updates subsequent games. A completed game produces a ranked history entry available for viewing and export. Offline exact matching remains available without the optional similarity model. Include the verification totals and the two BB outcomes from this record.

**Team assembly.** Give the Scrum Master the two WB PDFs in numerical order for section 2.a of iteration3_tests_Cheetah, the two BB PDFs for 2.b and QuestionBankTestResults.pdf for 2.c. Retain the IDs and developer lines. The team file needs eight white-box and eight black-box cases and each partner's JUnit table. Include the code and tests in iteration3_Cheetah. Add the system paragraph above to iteration3_report_Cheetah and record actual sprint work and evidence in iteration3_scrumReport_Cheetah. Confirm the team topic register matches these retained topics and identify the authors of contributed questions. Preserve the other contributors' sections.

**R8 procedure.** Use the same portable ZIP on a second physical machine, preferably macOS. Record machine, OS, architecture, Java version, archive hash, date and result. Extract to a new folder with spaces. Use a disposable OS account with no prior game data. Do not copy an authentication key or live database. Check the three boards and 40 questions with the command above. Launch normally, check artwork, both languages, a question and AI turn, then finish a game. Use the team's evaluation login offline to edit a test question. Quit and relaunch. Check the edit and history, then verify exact duplicate detection in a second extracted copy without dist/model. On macOS use `bash RUN_ON_MAC.command` if executable permissions are absent. Run BUILD_MAC_APP.command on macOS with a JDK if a native image is required. Record failures and retest fixes. A local Windows image does not establish this result.

**R7 procedure.** Review the selected changes on test-2 before pushing. Have the team review the PR and resolve any conflicts with the responsible owners. Verify the approved main revision with a clean build, full JUnit, Ant test-all and packaged integration checks. Record the merged revision and results.
