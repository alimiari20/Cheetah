# Cheetah Ludo — Prototype GUI Edition (Java Swing + MVC)

A playable, editable **cross-platform Java 17+ desktop game** for **Eclipse IDE**. The interface is based on the 24-page `Prototype_Cheetah.pdf` reference: royal-blue background, yellow calls to action, colorful Ludo board, and interactive views for the main menu, setup, first-player roll, gameplay, questions, surprises, history and question administration.

This is a **native Swing GUI**. It is not React, JavaFX, a browser page, or a static PDF screenshot. It uses standard Java only and the same source/JAR works on **Windows 10/11, macOS Intel and Apple Silicon**, and Linux when Java 17+ and a graphical desktop are present.

## How to RUN the actual game

### Eclipse (Windows or Mac)

1. Extract the complete project folder. If you imported an older version previously, **do not click its Run button**; select the new `Main.java` file and run that instead.
2. Open **Eclipse IDE for Java Developers**.
3. **File → Import → General → Existing Projects into Workspace**.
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
| Match Complete | Winner and final ranking dialogue, local history save |
| Game History | Completed games table, individual ranking details and Export CSV |
| Question Administration | Search questions, add/edit/delete, Unicode support, local persistence; enforces **at least 30 questions** and at least one question per difficulty |

### Limits versus the prototype PDF

The PDF is a visual prototype with many demonstrations of specific SRS test scenarios. This edition reproduces the **actual interactive game screens**, not every frozen demo sequence or pixel of the web prototype. It does **not** include an authenticated remote administrator account, replayable named SRS demonstration scenes, or question archive management.

## Offline administrator access

### Prepare the teaching assistant's credentials

1. Choose a unique evaluation password of at least 12 characters and a different random Authentication Code of 16 to 128 characters. Use a password manager to generate and store both values. Keep these credentials separate from your personal administrator credentials.
2. Deliver **CheetahLudo.jar** with its sibling `lib/` and `model/` directories through the submission channel. Share the two evaluation credentials privately with the teaching assistant, separately from the submission. The same pair is entered during local setup and subsequent sign-ins.
3. The teaching assistant needs Java 17 or later and a graphical desktop. In a terminal in the folder containing the submitted JAR, run:

   ```bash
   java -jar CheetahLudo.jar --setup-admin
   ```

   Enter and confirm the supplied password, then enter and confirm the supplied Authentication Code. The terminal hides what you type. Run setup once under the same operating-system account that will run the game. An existing administrator account is protected from being overwritten. If that account is for another Cheetah Ludo installation, use a fresh operating-system user profile for evaluation.
4. Run `java -jar CheetahLudo.jar`, select **Admin Login**, enter the password, and then enter the Authentication Code. **Question Management** and the other administrator tools are available from the dashboard. Setup and sign-in both work offline.

### Existing installations

Enter the existing administrator password in **Admin Login**. If the installation still has a password-only credential file, the app prompts you to create and confirm an Authentication Code before opening the dashboard. Your saved password and profile email carry forward.

Use **Admin Dashboard → Account Settings** to see the code status and change or generate the code. Both actions request the current password and code. Generation displays the new code once, after saving it. Save it before closing the dialog. Each change immediately replaces the previous code.

The password and code use independent salts and PBKDF2-HMAC-SHA256 with 600,000 iterations. The local account uses `${user.home}/.cheetah-ludo/admin.credentials`. The password and code each have a five-attempt limit and a five-minute lockout that survives restarts. The profile email is informational. Lost codes cannot be recovered from their hashes, so keep a secure copy. Anyone who controls the operating-system user profile or can modify the JAR can replace the local application or its state.

The 36 original Excel questions are bundled. Your locally edited question bank is read at the start of a new game.

## Where to edit (strict MVC)

- **Model**: `src/model/` — game state, boards, turns, dice, moves, rules, piece captures, questions.
- **Controller**: `src/controller/GameController.java` — user actions and modal orchestration.
- **View / GUI**: `src/view/` — every screen and widget, with shared styles in `Theme.java` and `UiKit.java`.
- **Repositories**: `src/model/` (HistoryRepository, QuestionRepository) — local CSV match history and question bank persistence.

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

Edited questions: `${user.home}/.cheetah-ludo/questions.tsv`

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
Ant runs the standalone regression and question-model tests before packaging. Run
`ant test-semantic-desktop` on a graphical desktop to also exercise the real editor buttons.
To run the JUnit board-generation and existing standalone tests together, use `mvn test`.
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

The GUI and modal flow were also tested on a virtual desktop: main menu → setup → first-player competition → four-player game, and answering/applying a question. That is not a substitute for direct testing on your specific Windows or Mac machines.

## GUI preview images

View these files in `docs/screenshots/`:

- `01-main-menu.png`
- `02-setup.png`
- `03-first-player.png`
- `04-game-hard.png`
- `05-question.png`
- `06-game-history.png`
- `07-question-admin.png`

More mapping detail: `docs/PROTOTYPE_UI_MAPPING.md`.

## Troubleshooting

- **Console prints `CHECK PASSED`, but no window**: run `Main.java` / `CheetahLudo-Game`, not `CheetahLudo-Check`.
- **Java not found**: install Java/JDK 17 or newer. Run `java -version`.
- **Can't find class `Main`**: import the folder as an Existing Eclipse Project (don't create an unrelated blank project). Refresh and clean/rebuild.
- **No board data/questions**: keep the full ZIP extracted; check `java -jar dist/CheetahLudo.jar --check`.
- **Mac app hidden**: the Swing window opens separately from the Eclipse Console; use macOS window switcher.
- **Windows SmartScreen warning on a manually packaged EXE**: unsigned local builds may show a warning. Only run software you trust.

See also `docs/TROUBLESHOOTING.md`. No external Java libraries are required.
