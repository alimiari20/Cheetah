# Cheetah Ludo

[![Quality checks](https://github.com/alimiari20/cheetah/actions/workflows/quality.yml/badge.svg?branch=main)](https://github.com/alimiari20/cheetah/actions/workflows/quality.yml?query=branch%3Amain)
[![Windows tests](https://github.com/alimiari20/cheetah/actions/workflows/windows.yml/badge.svg?branch=main)](https://github.com/alimiari20/cheetah/actions/workflows/windows.yml?query=branch%3Amain)
[![Mac tests](https://github.com/alimiari20/cheetah/actions/workflows/mac.yml/badge.svg?branch=main)](https://github.com/alimiari20/cheetah/actions/workflows/mac.yml?query=branch%3Amain)

A desktop Ludo game in Java 17 and Swing for 2 to 4 players, against people or the computer. Players answer questions, meet surprises, race on three boards, and can team up against the cheetah. A second mode, **Ludo x Jackaroo**, is played two against two. The whole game is in English and Hebrew.

| | |
|---|---|
| ![Main menu](docs/images/menu.png) | ![Game setup](docs/images/setup.png) |
| Main menu | Game setup with a live preview of the board |
| ![A match against the cheetah](docs/images/game.png) | ![The same match in Hebrew](docs/images/game-hebrew.png) |
| Everyone against the cheetah, medium board | The same match in Hebrew |

**Start it:** `java -jar dist/CheetahLudo.jar` (Java 17 or newer).

## Quality

The badges show the state of the main branch. These checks run on a clean computer for every pull request and after every merge into main, and the results and reports are on the [Actions page](https://github.com/alimiari20/cheetah/actions).

| Check | Result on 25 December 2026 | On GitHub |
|---|---|---|
| Automatic tests (JUnit 5) | 2,534 tests, 0 failed | A failed test turns the run red |
| Code coverage (JaCoCo) | 94.4% of the lines, 82.4% of the branches | Under 92% of the lines turns the run red |
| Mutation test of the game rules (PIT) | 1,133 of 1,172 planted mistakes caught | Under 95% caught turns the run red |
| Static analysis (SpotBugs and FindSecBugs) | 286 findings: 4 high, 162 medium, 120 low; the high ones were read and are harmless | A new high-priority finding turns the run red |
| MVC layers (ArchUnit) | 11 tests, no departure from the layers | A departure turns the run red |
| Desktop and question-model programs (Ant) | The programs of the `test` folder | A failed program turns the run red |
| Windows and Mac | The same tests on both; on a Mac, a test that needs the game window in front is skipped, with its reason, if macOS keeps the window behind | Each has its own badge |

- The static analysis led to a real bug: on a computer set to Arabic, LAST MOVES lost the names of the players. It is fixed, and [ArabicComputerTest](test-junit/view/ArabicComputerTest.java) guards it.
- The Windows run led to another one: a player who ran the game as administrator could not open the questions or the saved games. It is fixed, and [FileOwnerTest](test-junit/model/FileOwnerTest.java) guards it.
- [ArchitectureTest](test-junit/com/cheetahludo/ArchitectureTest.java) checks that the rules of the game know no screen, that only the database layer speaks SQL, and that every screen stays in the view.

Run them yourself:

```bash
mvn test                                              # all tests
mvn -Pcoverage test                                   # target/site/jacoco/index.html
mvn -Panalysis compile spotbugs:spotbugs              # target/reports/spotbugs.html
mvn -Pmutation test-compile pitest:mutationCoverage   # target/pit-reports/index.html
```

## Quick start

Run `java -jar dist/CheetahLudo.jar` with a Java 17+ graphical runtime. **New Game** opens Regular Ludo. **Ludo 13** opens practice, manual 2v2 setup and saved team matches. Both modes use the same local SQLite profile. Keep your existing profile directory and its keys when upgrading.

[Release evidence and acceptance](docs/ludo13/TESTING.md) · [Rules and controls](docs/ludo13/README.md) · [دليل المبتدئين](docs/ludo13/guide-ar.pdf) · [Automated walkthrough](docs/ludo13/walkthrough.mp4) · [Database](docs/SQLite.md)

## How to RUN the actual game

### Eclipse (Windows or Mac)

1. Extract the complete project folder. If you imported an older version previously, **do not click its Run button**; select the new `Main.java` file and run that instead.
2. Open **Eclipse IDE for Java Developers**.
3. **File → Import → Maven → Existing Maven Projects**.
4. Select the folder containing `.project`, choose **Cheetah**, and click **Finish**.
5. Make sure **Project → Build Automatically** is checked and Eclipse has JDK 17 or newer.
6. Open `src/com/cheetahludo/Main.java`, right-click → **Run As → Java Application**.
7. The **CHEETAH LUDO** graphical main menu appears in a **separate desktop window**.

**Important:** run `CheetahLudo-Game.launch` or `Main.java` to open the window. The old `CheetahLudo-Check` launch option is not bundled in this version. The `--check` argument prints diagnostics and never opens the GUI.

### Windows (without Eclipse)

- Extract the ZIP, open the project folder, double-click `RUN_ON_WINDOWS.bat`.
- Java 17+ must be installed unless you build the self-contained Windows app.
- For a bundled Java runtime, run `BUILD_WINDOWS_APP.bat` **on a Windows computer with a full JDK**. This uses `jpackage` to produce `release/CheetahLudo/CheetahLudo.exe` together with its runtime. Copy the **whole folder**; the `.exe` by itself is not portable.

### macOS (without Eclipse)

Extract the ZIP and run `RUN_ON_MAC.command`, or from Terminal:

```bash
cd /path/to/CheetahLudoEclipse
bash RUN_ON_MAC.command
```

If macOS warns about a downloaded script, run it with Terminal as above. Java 17+ is required. Apple Silicon uses the same `.jar` when a compatible Apple Silicon JDK is installed.

### Run the JAR directly

```bash
java -jar dist/CheetahLudo.jar
```

`java -jar dist/CheetahLudo.jar --check` tests Java/resources; it does **not** launch the game.

## Screens and functionality

| View | Implemented behavior |
|---|---|
| Main Menu | Large Cheetah Ludo brand, New Game, Game History, Exit, local administrator tools toggle |
| Game Setup | 2–4 players, editable names, **clickable unique player colors**, Easy/Medium/Hard selection and live board preview |
| First Player Roll | Individual dice clicks, highest result wins, automatic tie-break, starts clockwise |
| Easy / Medium / Hard Game | 15×15 / 17×17 / 19×19 board, player cards, dice, movement status, playable tokens, safe squares, captures, exact finish, blocked paths |
| Question Square | Multiple-choice modal, answer feedback, explanation and forward/backward movement |
| Surprise Square | Modal explaining the random effect; outcome applied in game engine |
| Player replacement (bonus) | The AI plays for a human who steps away or does not react, and a summary tells them what happened: `docs/PLAYER_REPLACEMENT.md` |
| Match Complete | Winner and final ranking dialogue, local history save |
| Game History | Chronological mode filters, individual or team results, statistics, replay and CSV |
| Question Administration | Search questions, add/edit/delete, Unicode support, local persistence; enforces **at least 30 questions** and at least one question per difficulty |

### Limits versus the prototype PDF

The PDF is a visual prototype with many demonstrations of specific SRS test scenarios. This edition reproduces the **actual interactive game screens**, not every frozen demo sequence or pixel of the web prototype. It does **not** include an authenticated remote administrator account, replayable named SRS demonstration scenes, or question archive management.

## Offline administrator access

### Sign in to an evaluation installation

`dist/CheetahLudo.jar` contains the salted verifiers of the dedicated evaluation account, so **Admin Login** opens on any computer with only the JAR. Enter the evaluation password and Authentication Code listed in section 1.5 of the Iteration 2 system report. The first login imports the two salted verifiers only if the OS profile has no account. A file `admin-evaluation.verifiers` placed beside the JAR is used instead of the built-in copy. Sign-in works offline.

The administrator account belongs to the operating-system profile. Use separate OS accounts when players and administrators need separate trust boundaries. If this profile already has a Cheetah Ludo administrator, use the existing account or use a fresh OS profile for independent evaluation.

To prepare a dedicated evaluation bundle, run `java -jar dist/CheetahLudo.jar --create-evaluation-verifiers dist/admin-evaluation.verifiers` in an interactive terminal. Enter two unique, high-entropy evaluation secrets at the masked prompts. To change the built-in evaluation account, replace `src/security/admin-evaluation.verifiers` with the new bundle and rebuild the JAR. Anyone holding the bundle can attempt offline guesses. Do not reuse personal credentials or copy a personal credential file.

For a separate local installation without an evaluation bundle, the authorized owner can run `java -jar CheetahLudo.jar --setup-admin` from an interactive terminal.

### Existing installations

Enter the existing administrator password in **Admin Login**. If the installation still has a password-only credential file, the app prompts you to create and confirm an Authentication Code before opening the dashboard. Your saved password and profile email carry forward.

Use **Admin Dashboard → Account Settings** to see the code status and change or generate the code. Both actions request the current password and code. Generation displays the new code once, after saving it. Save it before closing the dialog. Each change immediately replaces the previous code.

The password and code use independent salts and PBKDF2-HMAC-SHA256 with 600,000 iterations. The local account uses `${user.home}/.cheetah-ludo/admin.credentials`. The password and code each have a five-attempt limit and a five-minute lockout that survives restarts. The profile email is informational. Lost codes cannot be recovered from their hashes, so keep a secure copy. Anyone who controls the operating-system user profile or can modify the JAR can replace the local application or its state.

The 40 original Excel questions are bundled. Your locally edited question bank is read at the start of a new game. A computer that still has the unchanged questions of an older version gets the new ones on the next start; a question bank that an administrator edited is never replaced.

## Where to edit (strict MVC)

- **Model**: `src/model/` — game state, boards, turns, dice, moves, rules, piece captures, questions.
- **Controller**: `src/controller/GameController.java` — user actions and modal orchestration.
- **View / GUI**: `src/view/` — every screen and widget, with shared styles in `Theme.java` and `UiKit.java`.
- **Repositories**: `src/model/` (HistoryRepository, QuestionRepository) — SQLite profile with CSV and workbook compatibility.

### Change the look

| Change | File |
|---|---|
| Blue background, gold buttons and component styling | `view/Theme.java`, `view/UiKit.java` |
| Main menu, in-game HUD and player cards | `view/GameFrame.java` |
| Player/setup screen | `view/SetupPage.java` |
| Interactive Ludo board and tokens | `view/BoardPanel.java` |
| First-player selection | `view/FirstPlayerDialog.java` |
| Question popup | `view/QuestionDialog.java` |
| Game history | `view/HistoryPage.java` |
| Question editor | `view/QuestionAdminPage.java` |

The Model and Controller do not depend on the specific theme, so you can redesign UI screens without editing game rules.

## Local data

Game history: `${user.home}/.cheetah-ludo/history.csv`

Question bank: `${user.home}/.cheetah-ludo/questions.xlsx`, with a backup copy `questions.backup.xlsx` (created from `src/data/questions_Cheetah.xlsx` on first start; edit questions only from the Admin screen)

Local question files and their authentication keys use owner-only file permissions on supported file systems. An HMAC-SHA-256 tag authenticates saved question data. Gameplay can fall back to bundled questions when the local bank is damaged or missing. Legacy unsigned banks remain readable and gain authentication when saved.

Release JARs contain gzip-wrapped question resources to reduce direct exposure of the answer columns when browsing or extracting the JAR. The original source assets and editable local format are preserved. Anyone with the offline executable can decompress the resources, and anyone with access to the operating-system owner account can read the local bank and key.

`user.home` means your Windows/Mac home folder, **not** the project folder. Edits persist on the current computer; copying the project alone doesn't copy another PC's saved history or edited questions. The bundled question bank remains inside the source/JAR as a fallback.

## Build and tests

With Apache Ant installed:

```bash
ant prepare-question-ai
ant clean jar
```

The preparation target downloads the pinned libraries and verifies the model and tokenizer checksums.
After preparation, the build, gameplay, and question analysis can run offline.
Distribute `dist/CheetahLudo.jar` with its sibling `dist/lib/` and `dist/model/` directories.
Include both companion directories in the delivered package. Git ignores these generated assets.
Ant runs the standalone regression and question-model tests before packaging. Run
`ant test-semantic-desktop` on a graphical desktop to also exercise the real editor buttons.
To run Jupiter 5 and the independent standalone regressions together, use `mvn test`.
In Eclipse, use **Maven → Update Project** after pulling in the dependencies, and run
`ant prepare-question-ai` from the project root to provision the model for launches from Eclipse.

Question Management checks the editable bank and all original Excel prompts before saving.
Exact duplicates are blocked. Semantic matches require an explicit save decision.
**AI Suggest Difficulty** compares a complete draft with cognitive-task examples and labeled bank
questions, and considers the semantic proximity of the correct answer to its distractors.
Applying a recommendation changes the difficulty selector. Saving is still a separate action.
Recommendations are advisory and the bank is too small for calibrated confidence estimates.

Question analysis uses the Apache-2.0 multilingual MiniLM model and DJL tokenizers with the MIT
ONNX Runtime. The model and tokenizer total about 122 MiB, and the runtime libraries about
155 MiB. The supplied AVX2 bundle is verified on Windows x64 with Java 17 bytecode.
Other platforms require compatible native libraries and a matching model variant where needed.

```bash
ant run
```

### Platform-specific question analysis

Intel macOS builds use DJL 0.29.0 for its bundled x86_64 tokenizer. Other platforms retain DJL 0.33.0. Maven and Ant select the version at build time. For offline analysis use the matching model and libraries generated together with the JAR. After switching platforms run the preparation and assembly steps on the target platform. The standalone JAR can launch both games, use SQLite and compare exact question text without the optional model.

## Current screens

See the [packaged walkthrough and screenshots](docs/ludo13/TESTING.md#desktop-evidence). The older images in docs/screenshots are historical design references.

More mapping detail: `docs/PROTOTYPE_UI_MAPPING.md`.

## Troubleshooting

- **Console prints `CHECK PASSED`, but no window**: run `Main.java` / `CheetahLudo-Game`, not `CheetahLudo-Check`.
- **Java not found**: install Java/JDK 17 or newer. Run `java -version`.
- **Can't find class `Main`**: import the folder as an Existing Eclipse Project (don't create an unrelated blank project). Refresh and clean/rebuild.
- **No board data/questions**: keep the full ZIP extracted; check `java -jar dist/CheetahLudo.jar --check`.
- **Mac app hidden**: the Swing window opens separately from the Eclipse Console; use macOS window switcher.
- **Windows SmartScreen warning on a manually packaged EXE**: unsigned local builds may show a warning. Only run software you trust.

See also `docs/TROUBLESHOOTING.md`. No external Java libraries are required.
