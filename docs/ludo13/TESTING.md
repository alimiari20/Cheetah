# Release qualification · 24 December 2026

**Recommendation — CONDITIONAL.** The candidate is suitable for acceptance testing on the verified configuration. Hold general release until the remaining desktop, language and accessibility checks below have been signed off.

[Review, performance and security](REVIEW.md) · [Per-suite results](results.csv) · [Coverage by class](coverage.csv) · [Reproduction](verification/README.md) · [Walkthrough](walkthrough.mp4) · [Arabic guide](guide-ar.pdf) · [Team CSV](team-example.csv)

## Build provenance

| Item | Evidence |
| --- | --- |
| Fetched test baseline | `146e7b36b26680a598833b2b3d7b29a62d541d2e` |
| Tested source | `92c1f8257edbb169174790a4c1e2909fe990c164` |
| Binary commit | `c5526c9426ce0c6bcade3b2a07dbeaf075d0c00b` |
| JAR SHA-256 (qualification build) | `f63a2d50d29033d63e12be85c79946e9aa61792b1918de874abb4ddbbed86dff` |
| JAR SHA-256 (current, localization update) | `2436065a7630c9e3a55ec1c01f4256f5ea8805130ee491e4010768a8b76bcbf8`, see [English and Hebrew localization](#english-and-hebrew-localization--24-december-2026) |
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

## English and Hebrew localization · 24 December 2026

**Result — automated sign-off passed; native-reader review still open.** Every screen the audit opens shows no unintended English in Hebrew, reads right to left in Hebrew and left to right in English, and cuts no label or button text. A Hebrew speaker has not yet reviewed the wording or bidirectional punctuation by eye.

The existing architecture was kept: English source strings, the `HebrewMessages` catalog with `{n}`/`{nt}` templates, `Messages.set`/`bind` for live switching and the `language` preference. No gameplay rule, database schema or artwork changed.

### Defects found and fixed

| # | Defect | Where it showed | Fix |
| ---: | --- | --- | --- |
| 1 | The whole Ludo 13 board read left to right in Hebrew | Board, cards, side panel, victory dialog | The page is added after the frame's one-time refresh; `GameFrame.openTeams` now applies the current language and direction |
| 2 | Practice dialog read left to right; sentence-final periods at the wrong end | Learn by playing | `FirstPlayPractice.open` applies the current direction |
| 3 | Practice progress, team line and die face went blank or reverted on a language change | Practice | Labels are bound instead of written once |
| 4 | Regular replay event counter went blank on a language change | Regular replay | Bound with `Messages.set` |
| 5 | History and statistics table cells were left aligned under right-aligned headers | History, Statistics | Cell renderers now take the table direction (`Messages.orientRenderers`) |
| 6 | Hebrew button labels cut with “…” (Save & exit, Watch replay and others) | Ludo 13 board, History | A themed button's fixed width is now a minimum; the Ludo 13 action row sizes to its longest label |
| 7 | The match-end save-failure sentence was cut off | Regular match end | The message wraps inside the dialog |
| 8 | English in Hebrew mode: computer-turn tooltips, “Legal moves” and practice accessibility names, the `LUDO 13` titles of the mode's dialogs, the practice window title, the board heading, 15 question categories, file-chooser tooltips and labels | Ludo 13 board and dialogs, question dialog, question admin list, CSV export | Routed through the catalog; 40 keys added and the category template now translates its argument |
| 9 | Replay answers reused statistics column labels (“the correct answer”, plural “wrong ones”) | Ludo 13 replay | Dedicated “תשובה נכונה” / “תשובה שגויה” |
| 10 | A question without Hebrew silently appeared in English inside a right-to-left layout | Question dialog, both replays | An explicit notice; that question's prompt, answers and explanation keep left-to-right order with A–D letters |
| 11 | Ludo 13 team CSV export used an untranslated chooser | Team CSV | Uses the shared translated chooser |
| 12 | Four duplicate catalog keys, two with conflicting Hebrew | Admin security messages | Earlier duplicates removed; the values players already saw are kept |
| 13 | Save choosers offered “Open” and “Look In:” in both languages (pre-existing): labels were copied before the dialog type was known and restored on every refresh | Regular and Ludo 13 CSV export | The chooser re-reads the current language's Swing labels and keeps the Save texts; the Type column's “Generic File”/“Directory” are translated too |
| 14 | The duplicate-question review showed both prompts in English | Question admin | Prompts follow the active language; one without Hebrew stays English, left to right |

The catalog also outgrew the class-file limit for one constant (65,535 UTF-8 bytes). It is now two text blocks read as one; lookup and format are unchanged.

### Build and regression

| Item | Evidence |
| --- | --- |
| Tested source | Full run: `70633637f273e0bbaf50f6c7a1b52cd98e1a0694`. The JAR is built from `ace8c11`, which adds the duplicate-review fix (#14) and the admin dialog audit; for that change only the Hebrew, admin, away-player, login and question-edit suites were rerun, not the full suite |
| Full Jupiter run | 2,128 discovered, 2,123 passed, 0 failed, 0 errors, 5 Windows-only skips (the same five as above); 136 suites, BUILD SUCCESS in 8 min 29 s, with the foreground-focus agent |
| Standalone checks in the same build | 111 PASS lines, no FAIL |
| JAR | `dist/CheetahLudo.jar`, Ant `assemble-jar` into a fresh build directory |
| JAR SHA-256 | `2436065a7630c9e3a55ec1c01f4256f5ea8805130ee491e4010768a8b76bcbf8` |
| JAR checks | Class-file version 61 (Java 17); all 325 Ant-compiled classes identical to their entries; no test classes; `--check` passed on an empty user home with 40 questions |

The figures in *Automated results* above belong to the earlier qualification run and were not merged with these.

### How it was checked

`HebrewScreenAuditTest` (9 tests) opens each screen in Hebrew, walks every visible component and inspects labels, buttons, tooltips, accessible names and descriptions, titled borders, table headers and cells, combo and list items and window titles. It fails on any English word outside player names, key caps (Esc, Alt), CSV, UML, the language picker's own “English”, match identities, file-system folder names and English terms that the curated Hebrew question translations keep on purpose. The same walk checks layout: text Swing would truncate, Hebrew text starting at the left of a wider left-to-right component, and table cells against the language direction.

| Test | Covers |
| --- | --- |
| regularLudoScreensAreHebrew | Main menu, setup, history (regular and team rows), rules, regular replay, match end with the three real save messages, admin dashboard, question admin, statistics |
| aRegularGameStartedByTheControllerIsHebrew | The first-player dialog and the live board after a real controller start |
| ludo13DialogsAndHistoryAreHebrew | Team setup, practice (dialog and three lessons), mode menu, settings, team summary and title, all 538 replay event descriptions of a complete match, replay dialog, team question dialog |
| ludo13BoardPauseAndVictoryAreHebrew | 25 samples of a live all-computer match while turns, moves and saves happen, the pause menu and the real victory dialog |
| fileChoosersAreHebrew | Save and open choosers used by both CSV exports |
| switchingLanguageAndBackRestoresEveryText | Hebrew → English → Hebrew on main menu, setup, history, regular replay, practice and the Ludo 13 board; every visible text must return unchanged |
| englishScreensAreLeftToRightAndUnclipped | The regular and Ludo 13 walks in English: no right-to-left text and no truncation |
| adminSecurityAndAwayDialogsAreHebrew | Admin login and authentication-code prompts, new and generated codes, account and security settings, security dashboard, players and substitute dialogs, away prompt, while-you-were-away summary, difficulty and duplicate question reviews |
| theAuditDetectsEnglish | Negative control: the scanner reports English on an English screen |

`HebrewCatalogTest` (9 tests, 10 cases) checks that each of the 262 English literals passed to a translating call in `src/view` and `src/controller` resolves to Hebrew, that catalog keys are unique and every value contains Hebrew (UML excepted), that nested template arguments are translated, that all 40 bundled questions have a Hebrew prompt, four answers and a translated category, the untranslated-question notice in the live dialog and in both replays, that the language choice is read back from the preference store as startup does, and, in English and Hebrew, that a save chooser's button and folder label say Save and Save In (this test failed before fix 13). All 40 inline `TeamBoard.t(English, Hebrew)` pairs were checked separately: none has English in its Hebrew half.

As a control, the board-direction fix was removed temporarily: the audit then failed on the board's left-to-right text, so the direction check detects the original defect. Each layout finding was compared with a screenshot before it was fixed or classed as a false positive; the measurement was then corrected for the false positives (fixed-width buttons, double-counted margins, labels sized to their text).

### Hebrew screenshots

The 22 images in [hebrew/](hebrew/) were painted by the audit while the application classes were loaded from the packaged `dist/CheetahLudo.jar` (not from `target/classes`), at 1280 × 820 with reduced motion. They show the screens' real components; operating-system title bars are not included. Player names are fixture data, and the Ludo 13 history row's 00:00:00 duration comes from an in-memory test match with no wall-clock time.

| Group | Images |
| --- | --- |
| Regular Ludo | [Menu](hebrew/main-menu.png) · [Setup](hebrew/regular-setup.png) · [First player](hebrew/regular-first-player.png) · [Game](hebrew/regular-game.png) · [Rules](hebrew/rules.png) · [Match end](hebrew/regular-match-end.png) · [Replay](hebrew/regular-replay.png) |
| Ludo 13 | [Menu](hebrew/ludo-13-menu.png) · [Team setup](hebrew/ludo-13-setup.png) · [Practice](hebrew/ludo-13-practice.png) · [Board](hebrew/ludo-13-board.png) · [Pause](hebrew/ludo-13-pause.png) · [Question](hebrew/ludo-13-question.png) · [Settings](hebrew/ludo-13-settings.png) · [Victory](hebrew/ludo-13-victory.png) · [Replay](hebrew/ludo-13-replay.png) |
| Shared | [History](hebrew/history.png) · [Statistics](hebrew/statistics.png) · [Admin dashboard](hebrew/admin-dashboard.png) · [Question admin](hebrew/question-admin.png) · [Save chooser](hebrew/save-file-chooser.png) · [Open chooser](hebrew/open-file-chooser.png) |

Reproduce with `mvn test -Dtest=HebrewScreenAuditTest "-DargLine=-Daudit.screenshots=$PWD/docs/ludo13/hebrew"` on a graphical desktop.

### Not covered

- No native Hebrew reader has reviewed wording, tone or punctuation. The 54 strings whose symbols or Latin text are most likely to sit on an unexpected side are listed for review in [hebrew-review.md](hebrew-review.md). Swing lays out a label that begins with a symbol (for example `? אתגר שאלה`, `⌂ תפריט`) by Unicode bidirectional rules; whether each symbol sits on the expected side was not judged by a reader.
- The admin, security and away dialogs are audited with fixture data; their real authentication and file side effects are covered by the existing admin and away-player suites, not by the audit.
- Imported question translations are checked for presence, not quality. Questions an administrator adds without Hebrew are announced, not translated.
- The language preference was verified by reloading it the way startup does, inside one JVM. The packaged walkthrough's full restart predates this change.
- Layout was checked at 1280 × 820 only. Other window sizes and display scales rely on the existing layout suites.

## Acceptance checklist

- [x] One entry point and Java 17 JAR, original boards, shared profile and both game modes.
- [x] Manual 2v2 setup, all three pairings, controller handoff, team outcome, seeded invariants and unchanged five rule.
- [x] Jupiter-only project, clean desktop run, per-suite and coverage exports.
- [x] Additive upgrades, recovery, settings persistence and read-only reporting checks on synthetic profiles.
- [x] English and Hebrew automated fixtures, initial team summaries, live text changes, RTL, layout, contrast and reduced-motion controls.
- [x] Question editing, translation fixtures, offline semantic comparisons and admin account restart on the tested configuration.
- [ ] Windows and Linux desktop runs, including five Windows-specific checks, remain **NOT VERIFIED**. Apple Silicon and a fresh Eclipse IDE import were also unavailable.
- [ ] Human first-use sessions, physical assistive devices, audio output and every display scale remain **NOT VERIFIED**.
- [x] Automated bilingual audit of every regular and Ludo 13 player screen, the file choosers and replay events: no unintended English, correct direction, no clipping; questions without Hebrew are announced and shown left to right.
- [ ] Native Hebrew reader review remains **NOT VERIFIED**; the strings to check are listed in [hebrew-review.md](hebrew-review.md).
- [ ] No independent assertion of zero defects or full security certification. Recheck long histories, platform-specific native libraries and concurrent access on target deployments.
