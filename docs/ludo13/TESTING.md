# Verification on macOS · 23 December 2026

[Per-class results](results.csv) · [Walkthrough](walkthrough.mp4) · [Match CSV](team-example.csv)

## Final result

The final two groups covered 2,103 tests. **2,098 passed, 5 Windows-only checks were skipped, and none failed.** All seven new JUnit 4 tests passed.

| Final group | Tests | Passed | Failed | Skipped |
| --- | ---: | ---: | ---: | ---: |
| Maven Surefire, three forks, excluding the two window-activation classes | 2,086 | 2,081 | 0 | 5 |
| JUnit Platform with desktop foreground requests, both window-activation classes | 17 | 17 | 0 | 0 |

The five Windows checks were one each in BusySecurityFileTest, BusyGameFileTest and GameScreenLayoutTest and two file lock checks in QuestionEditWorkflowTest. The final Ant test target also passed. It covered the standalone game, AI, replay, rendering, tutorial, language, storage, and administration suites, including 1,152 capture scenarios and 2,198 AI decisions.

The class CSV uses baseline for the unmodified desktop suite, integrated for the first desktop run and final for the combined two groups. Empty fields indicate a class absent from that build. The smaller targeted reruns are excluded from the combined counts.

## Build and regression

The starting point was `92207ed` on `test`. Java 23.0.2 compiled the project for release 17. The Eclipse project retained its original m2e and JRE configuration. A clean Git export built successfully with `mvn -o -DskipTests package`. The distributed JAR came from Ant's `assemble-jar` target, using the repository's existing asset layout and local runtime dependencies.

The first restricted desktop fork exited with status 134. A headless baseline found one HeadlessException in VisualAccessibilityTest and skipped 491 tests. The desktop runs below supersede those partial runs. VisualAccessibilityTest passed all ten tests on the desktop.

| Desktop run | Tests | Failures | Errors | Skips |
| --- | ---: | ---: | ---: | ---: |
| Original project | 2,096 | 16 | 0 | 5 |
| Integrated project before the last adjustments and additional CSV test | 2,102 | 16 | 0 | 5 |
| Final focused regression covering team play, database, dialog, accessibility and layout | 57 | 0 | 0 | 1 |

Both unassisted runs failed the same nine TimerNoMoveBonusTest cases and seven TurnHelpTest cases while waiting for an active window. A separate JUnit Platform runner requested foreground focus through the desktop API on each frame opening, called toFront and requestFocus and executed both unchanged test classes against the packaged JAR. All 17 passed. The runner did not substitute a clock or bypass assertions. Do not add rerun counts to the initial test totals.

An early test tried to restore a blank database without a signed question checkpoint. The backup verifier rejected it. The corrected fixture loads the normal question repository, verifies the shared rows, preserves the key and moves the temporary live database aside before restore. The resize fixture was also corrected to use the installed board card. Both passed in the final focused regression.

## Gameplay verification

`java -jar dist/CheetahLudo.jar --check` passed. The distributed JAR has SHA-256 `e6dd07bac8225bf9ba591c010fbab646a57f841bbc379ad769113230dfe93f18`. Its manifest launches com.cheetahludo.Main. For the desktop walkthrough an external driver called that main method from a byte-identical copy of the JAR without the development classes or optional library directory. The driver used a temporary home, pressed Swing controls, enabled reduced motion and shortened the computer delay. No live player profile was used.

The video is a silent, time-compressed sequence of 101 captured Swing frames from the run. The driver used two human seats with automatic button clicks and two Hard computer seats. It exercised the [menu](0000-menu.png), [practice](0005-practice.png), [manual setup](0010-setup.png), save and exit, a full JVM restart, [resume](0015-saved.png), [questions](0024-question.png), [moves](0071-choice.png), [team victory](0093-victory.png), [results](0096-results.png), [replay](0097-replay.png) and [regular setup](0100-regularsetup.png). It sought to the middle of the recording. A separate read restored every replay state in sequence.

- The final match had 556 ordered frames, all 13 faces, eight seven-step splits, fourteen exchanges, nine skips and eleven actions with captures.
- Five correct and six incorrect answers each matched the preceding question ID. The profile had 40 shared questions.
- Maya and Noa reached 8/8. Omar and Lina had 5/8. The profile contained one completed team match, zero active checkpoints and zero regular matches. SQLite quick_check returned ok.
- The rule simulations separately completed 60 matches across all three partnerships with 17,788 rolls. Targeted tests covered turn validation, exact finish, helper moves, captures, blockades, illegal actions, bonus cancellation and team wins.
- The standalone SQL reference was applied twice to an in-memory SQLite instance. It retained one LUDO13 version row and integrity_check returned ok.

See [limitations](README.md#limitations) for remaining validation gaps.
