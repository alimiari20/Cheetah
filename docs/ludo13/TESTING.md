# Release qualification · 24 December 2026

**Recommendation — CONDITIONAL.** The candidate is suitable for acceptance testing on the verified configuration. Hold general release until the remaining desktop, language and accessibility checks below have been signed off.

[Review, performance and security](REVIEW.md) · [Per-suite results](results.csv) · [Coverage by class](coverage.csv) · [Reproduction](verification/README.md) · [Walkthrough](walkthrough.mp4) · [Arabic guide](guide-ar.pdf) · [Team CSV](team-example.csv)

## Build provenance

| Item | Evidence |
| --- | --- |
| Fetched test baseline | `146e7b36b26680a598833b2b3d7b29a62d541d2e` |
| Tested source | `92c1f8257edbb169174790a4c1e2909fe990c164` |
| Binary commit | `c5526c9426ce0c6bcade3b2a07dbeaf075d0c00b` |
| JAR SHA-256 | `f63a2d50d29033d63e12be85c79946e9aa61792b1918de874abb4ddbbed86dff` |
| Build | Clean single-branch local clone, JDK 23.0.2 with release 17, Ant 1.10.12, Maven 3.9.12 |
| Runtime | Temurin Java 17, Intel macOS, graphical desktop |

The baseline passed the Java 17 diagnostic and 11 targeted tests before migration. The same 11 passed after conversion. The final totals below come from one later Surefire run. No earlier attempts, manual probes, Ant programs or simulated games are added to those totals.

All 324 Ant-compiled application classes matched their JAR entries byte for byte. The manifest selects com.cheetahludo.Main. The JAR includes SQLite JDBC and the compressed factory workbook. It loaded the three original boards and 40 questions without sibling libraries on clean-profile startup. The optional offline model tests used the matching distribution libraries and model. No network-disconnection simulation was performed.

## Automated results

| Final Jupiter run | Count |
| --- | ---: |
| Discovered | 2,110 |
| Passed | 2,105 |
| Failed | 0 |
| Errors | 0 |
| Windows-only skips | 5 |

Surefire reported 134 suites in 3 min 14 s using three forks. A foreground agent requested real macOS window activation for Swing. No tests or assertions were disabled. The project declares only JUnit Jupiter 5.11.4. Seven classes were converted, including assertion message order, assumptions and temporary directories. The standalone Ant checks keep their original main methods.

The five skips were the Windows-guarded open-file checks in BusyGameFileTest and BusySecurityFileTest, the Windows-only smallest-window dice layout in GameScreenLayoutTest and the Windows-only lockedSql and lockedExcel assumptions in QuestionEditWorkflowTest. The macOS run cannot establish Windows file-lock behavior.

JaCoCo 0.8.13 recorded **10,982 of 14,088 lines (77.95%)** and **5,746 of 8,482 branches (67.74%)**. The model D13Game covered 400/454 lines, TeamMatch 158/163, MatchStore 195/205 and DatabaseMigration 34/34. D13Mode covered only 109/551 and MatchStatistics 30/57. The packaged walkthrough and independent mixed-history checks exercise these areas separately and do not change the coverage figures.

**Standalone regression.** The final Ant test-all target completed successfully in 8 min 46 s. The release checkout passed the core engine, model, workbook, replay, storage, security, tutorial and rendering checks. Those include 2,198 AI decisions, 1,152 capture scenarios, 129 AI special flows and nine human timeout cases. Two earlier attempts stopped at the missing native tokenizer described in the review. The final run also passed both continuous regular games, semantic comparisons, difficulty estimation, the editor and admin setup. The standalone admin setup fork logged a missing SQLite driver and exercised the existing file fallback. Its separate packaged Java 17 run with embedded SQLite passed without that warning. The desktop results are separate from the Jupiter totals.

## Rules, recovery and reporting

- The seeded simulation played 1,000 complete matches with seeds 130000–130999 using all three partnerships and Easy, Medium, Hard and mixed computer configurations. It recorded 305,688 rolls, 241,517 actions and 15,315 question effects. The checks cover legal plans, movement bounds, capture ownership, exact progress and team victory. All 13 faces appeared. The confirmed five rule caused 66 captures of a rolling teammate by a controlled enemy hero. The separate manual-pairing fixture finished 60 matches with 17,037 rolls.
- Fresh and existing base schema versions 1 and 2 upgraded with sample rankings and Hebrew preference intact. A future mode revision was refused. On a copy of an older team profile, the automatic v1 to v2 migration preserved all 556 frames. The combined checksum of ordered frames, match rows and question data was identical before and after. All 556 frames reopened, and SQLite returned integrity_check ok with no foreign-key violations.
- A child JVM halted with exit 77 after updating a revision in a transaction. Reopening recovered the exact prior roll at revision 2. Tests also exercised rollback, duplicate save rejection, conflicting edits, signed backup recovery, invalid winners, damaged checkpoints and journal corruption.
- A second JVM reopened nine prefixes of the final recording. The checked revisions were initial 1, after rolling 2, before confirmation 2, after replacement 3, AI turn 4, question 26, after answering 27, special choice 42 and victory 548. Committed properties and legal plans matched. These are reconstructed prefix fixtures. The walkthrough itself performed one complete JVM restart after saving.
- Copies of the team profile were paired separately with the final Medium (166 frames) and Hard (121 frames) regular recordings. Each contained two completed matches, six seats and three winning seats. Imports were repeated, and the regular capture and answer metrics agreed with the recording. Moving the replay sidecar aside left the report identical and did not recreate the missing file.
- Team reports use a mode-qualified match ID and seat number. A win rate per seat is one game’s outcome. The aggregate rate uses winning seats divided by participating seats. The original regular CSV remains independent. The team export records both winners without individual placings.

## Desktop evidence

The [2 min 28 s silent video](walkthrough.mp4) is a time-compressed sequence of 235 Swing window captures from the final Java 17 JAR. An external driver invoked the original main method in isolated JVMs, clicked controls, shortened computer delays and enabled reduced motion. The recording shows sampled states from start to finish. It is not a real-user study or a real-time screen recording. The driver set four names, selected a teammate, swapped colors, replaced Omar with Medium AI, saved a pending roll, exited and restarted. It selected suggested legal actions and answered questions for the remaining human seat.

Maya and Noa finished at 8/8, Omar and Lina at 7/8. The recording held 548 ordered states, all 13 faces, 15 splits, 13 swaps, six skips and ten actions with captures. Thirteen correct and nine incorrect attempts matched the preceding question IDs. The profile held 40 questions and 40 Hebrew translations. The team checkpoint retired. Starting Regular Ludo and rolling on Medium created one separate active regular checkpoint.

| Screen group | Captures |
| --- | --- |
| Start | [Menu](0000-menu.png) · [Mode](learn.png) · [Practice](0005-practice.png) · [Setup](0010-setup.png) |
| Team play | [Move](0071-choice.png) · [Seven](specialSEVEN.png) · [Jack](specialJ.png) · [Question](0024-question.png) · [Feedback](feedback.png) |
| Controls | [Settings](settings.png) · [Pause](pause.png) · [Replacement](replacement.png) · [Resume](0015-saved.png) |
| Results | [Victory](0093-victory.png) · [All games](0096-results.png) · [Statistics](stats.png) · [Replay](0097-replay.png) |
| Regular Ludo | [Setup](0100-regularsetup.png) · [First roll](firstroll.png) · [Board](regularboard.png) |
| Additional packaged UI fixtures | [Hebrew menu](hebrew.png) · [Hebrew pairing](hebrewsetup.png) · [Question editor](admin.png) |

The editor capture uses the packaged panel with factory data and inert callbacks. The authenticated admin workflows were tested separately. Replay testing exercised speed, seeking, forward, previous and play/pause. The SQLite checks and replay projections ran on the saved data. The regular integration suite visited every frame of the English Medium and Hebrew Hard matches.

## Acceptance checklist

- [x] One entry point and Java 17 JAR, original boards, shared profile and both game modes.
- [x] Manual 2v2 setup, all three pairings, controller handoff, team outcome, seeded invariants and unchanged five rule.
- [x] Jupiter-only project, clean desktop run, per-suite and coverage exports.
- [x] Additive upgrades, recovery, settings persistence and read-only reporting checks on synthetic profiles.
- [x] English and Hebrew automated fixtures, initial team summaries, live text changes, RTL, layout, contrast and reduced-motion controls.
- [x] Question editing, translation fixtures, offline semantic comparisons and admin account restart on the tested configuration.
- [ ] Windows and Linux desktop runs, including five Windows-specific checks, remain **NOT VERIFIED**. Apple Silicon and a fresh Eclipse IDE import were also unavailable.
- [ ] Human first-use sessions, physical assistive devices, audio output and every display scale remain **NOT VERIFIED**.
- [ ] Exhaustive bilingual sign-off, including system dialogs, exceptional paths and imported questions with no translation, remains **NOT VERIFIED**. English fallback remains possible.
- [ ] No independent assertion of zero defects or full security certification. Recheck long histories, platform-specific native libraries and concurrent access on target deployments.
