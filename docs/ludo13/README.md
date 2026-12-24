# Ludo 13 in Cheetah

[Gameplay video](walkthrough.mp4) · [Test report](TESTING.md) · [SQL migration](V1.sql) · [Application JAR](../../dist/CheetahLudo.jar)

Run `java -jar dist/CheetahLudo.jar` with Java 17 or newer. For Eclipse, import the existing Maven project at the repository root and run the original Cheetah launch configuration. The optional semantic question tools still use the existing model and libraries described in [SQLite setup](../SQLite.md).

## Play

1. Choose **Ludo 13** on the player menu. **Practice** walks through deployment, alternating teams and a seven-step split. Practice runs entirely in memory.
2. Choose **New match**. Set four names, colors and controllers. Selecting an occupied color swaps it with the current color. Selecting a teammate pairs the other two seats automatically. Check both team summaries before accepting.
3. Press **R** to roll. Choose a highlighted piece or use the move list. Arrow keys change the selection. Enter confirms the selected action. If no move is legal, use **End turn**. **Help me choose** only selects a suggestion.
4. Press **Esc** to pause. **Change seats** switches human or computer control in place, preserving the roll. **Save & exit** returns to the original menu. Reopen **Ludo 13 → Resume** to select an unfinished match. Restart creates a new match and leaves the earlier save available.
5. Bring all eight team heroes home. After finishing your own four, use your turns to help your partner. Both teammates share the result.
6. Open **Game history**. The mode filter shows **Regular Ludo**, **All games** or **Ludo 13**. Choose a Ludo 13 row to see both teammates and team totals, then **Watch replay** for playback with play/pause, previous/next event, speed (0.5×–4×) and a seek slider. **Statistics** summarizes the selected filter: games, wins, losses, win rate, team wins, captures, heroes home, correct and incorrect answers, accuracy and average duration. **Export CSV** writes the regular template, the team CSV, or asks which one under **All games**. Ludo 13 saves are resumed from **Ludo 13 → Resume**.

![Legal move and team progress](0071-choice.png)

## Regular Ludo rules

Choose two to four seats. The highest opening roll starts, with ties rerolled among contenders. Turns proceed clockwise. Roll a regular six to deploy. A six earns another roll, with the third consecutive six cancelled. Select a highlighted piece and follow its colored path. Land on an unprotected opponent to send it to its castle. Protected stars prevent capture and opposing double blocks stop passage. Reach Home exactly with all four heroes to win.

Easy uses the regular die. Medium and Hard multiply it by the Boost or UltraBoost value minus one. Follow the displayed legal moves, including reverse movement. Questions and surprises can move heroes or affect later rolls. The human timer skips an unrolled turn on expiry, except for a mandatory surprise roll. After rolling it selects a legal move if possible, respecting bonus rolls when blocked. See [absence and return](../PLAYER_REPLACEMENT.md) and the in-game Rules and Controls for turn assistance.

## Rules

The supplied team rules use the original Easy routes, castles, protected squares, home lanes and character art. Each of the thirteen faces has probability 1/13. The random animation runs independently of the model roll. A blocked or overshooting move is illegal.

| Face | Choices |
| --- | --- |
| A | Deploy or advance 1 or 11 |
| 2, 3, 8, 9 | Advance the number rolled |
| 4 | Reverse four on the shared track |
| 5 | Move a friendly hero or an exposed opposing hero five steps |
| 6 | Deploy or advance six and roll again. The third consecutive six cancels the roll |
| 7 | Move seven or share seven between two eligible heroes. Validate the second move after resolving the first |
| 10 | Advance ten or skip the next opponent |
| J | Exchange two exposed heroes of different colors on the shared track |
| Q | Advance twelve |
| K | Deploy or sweep thirteen, capturing unprotected opponents along the route |

**Five and capture ownership.** If Red and Yellow are partners, Red may move an exposed Blue hero onto an unprotected Yellow hero. Blue captures Yellow. The moving hero determines hostility, even though Red selected the move. As confirmed by the owner, this remains legal. The recorded action and capture count belong to the acting seat. Use the replay to identify the actual moving hero and victim.

**Star questions.** Easy has four stars and no dedicated question squares. A friendly hero landing on a star keeps the square's protection and triggers an Easy question. The current player answers. A correct answer moves the hero forward one step and an incorrect answer moves it back one step, subject to the ordinary movement checks. Effects do not generate a further question. This rule leaves the template and Regular Ludo unchanged.

## Storage

The application uses the normal profile and database manager. Schema versions for the base profile and existing extensions are unchanged. The [first migration](V1.sql) adds team storage. [Version 2](V2.sql) adds a filtered results index and the completed_matches view. See the [schema exported from SQLite](schema.sql). No manual SQL is required.

```mermaid
erDiagram
    games ||--|{ game_players : places
    games ||--o| replays : records
    replays ||--o{ game_events : contains
    game_events ||--o| dice_rolls : rolls
    game_events ||--o{ piece_movements : moves
    game_events ||--o| question_attempts : asks
    administrators ||--o{ authentication_verifiers : has
    administrators ||--o| administrator_lockouts : limits
    administrators ||--o{ security_events : logs
    application_settings {
        text name PK
        text value
    }
    mode_versions ||--o{ team_matches : versions
    team_matches ||--|{ team_frames : records
    team_matches ||..o| match_checkpoints : resumes
    questions ||--o{ question_answers : offers
    questions ||--o| question_translations : translates
    mode_versions {
        text mode PK
        integer version
    }
    team_matches {
        text id PK
        text mode FK
        text started
        text finished
        integer elapsed
        integer revision
        integer winner
    }
    team_frames {
        text match_id PK,FK
        integer revision PK
        blob state
        blob digest
    }
    match_checkpoints {
        text match_id PK
        integer revision
        text difficulty
        blob board
        blob state
        blob digest
    }
    questions {
        text id PK
        text difficulty
        text prompt
    }
```

The dashed checkpoint association uses the match UUID. The checkpoint table also holds Regular Ludo records. The question source ID lives in each relevant frame so later edits or deletions cannot change past replay content.

The shared profile also contains schema_versions, profile_content and question_checkpoint. The mode version describes SQL structure. Each LUDO13/1 frame holds Java Properties, including the original seats, controllers, team IDs, home counts, player totals, current seat, die, streak, bonus, skips, phase, piece positions, question rotation and pending landings. Moves carry actor, ordered legs and capture IDs. Question frames freeze the displayed answer order, ID, text and available Hebrew translation. Answer frames include the selected and correct slots, acting player, affected hero, actual movement and any captures.

The EDT takes a snapshot and locks input. A SwingWorker writes the next revision, frame and checkpoint in one transaction. A stale revision or a second attempt to finish a match fails. The final transaction retires only that match's active checkpoint and retains all frames. Backup verification checks the digests. On resume the model rebuilds legal actions from positions. Time is recorded in milliseconds across sessions, excluding explicit pauses and time between saved sessions. A replay restores snapshots without running AI, asking questions or writing results.

## Changed files

Paths in the table are relative to the repository root. Java names omit the .java extension.

| Files | Purpose |
| --- | --- |
| src/model/D13Game, TeamMatch | Supplied tactical rules, state, statistics and transitions |
| src/model/QuestionBank | Restore the shared question rotation |
| src/model/HistoryRepository, ReplayRepository | Access team entries and the ordered recording in the current profile |
| src/database/DatabaseInitializer, DatabaseMigration | Automatic additive mode migration |
| src/database/MatchStore, DatabaseBackup | Atomic revision writes, verified reads and backup validation |
| src/view/GameFrame, PlayerMenuPage, BoardPanel | Existing menu, keyboard handling, card lifecycle and destination highlights |
| src/view/D13Mode, D13MatchSetup, TeamBoard | Turn coordinator, seat selection and responsive play area |
| src/view/BeginnerGuide, FirstPlayPractice, FamilySettings, D13Soundscape | Legal move guidance, practice, accessibility choices and synthesized sound |
| src/view/QuestionDialog, HebrewMessages | Commit before feedback and translated interface text |
| src/view/HistoryPage, TeamHistory | Mode selection, results, playback and Excel-compatible UTF-8 team CSV |
| src/model/MatchStatistics, src/view/StatisticsDialog | Unified per-seat statistics for both modes, computed from persisted matches and replays |
| test-junit/model/MatchStatisticsTest | Statistics agree with saved frames; same names in two matches stay separate |
| pom.xml | Jupiter 5.11.4 and Surefire 3.5.2 |
| test-junit/model/D13GameTests, D13ManualTeamTests, D13TeamTests, TacticalRulesTest | Adapted rule fixtures and Jupiter coverage |
| test-junit/model/TeamPersistenceTest, test-junit/view/TeamSwingTest | Upgrade, duplicate writes, backup, play, export, practice and resize checks |
| dist/CheetahLudo.jar | Java 17 application with the original entry point and embedded SQLite |
| docs/ARCHITECTURE.md, docs/SQLite.md, docs/ludo13/ | Architecture, ERD, SQL, results and recorded walkthrough |

The existing DatabaseManager, ProfileSync, QuestionStore, QuestionRepository, admin authentication and workbook services are reused. Regular game CSV and replay codecs remain unchanged.

## Limitations

- Statistics identify a player as one seat in one match (`R<gameId>` or `T<matchId>` plus seat number). Display names are never used to merge players, so there is no cross-match per-person total. Team victories count once per winning team and are shared by both teammates; no individual ranking is derived from them. Regular matches recorded without a replay report wins only; their captures, homes and answers are shown as “—” and excluded from totals. The team CSV has one row per player with the same result for both teammates.
- Replay uses discrete states and the fixed Easy template. The recording keeps every action but does not reproduce audio or original animation timing. Long recordings consume space proportional to their frame count.
- Hebrew covers every player screen, dialog, error message and replay event of both modes, checked automatically (see [TESTING.md](TESTING.md#english-and-hebrew-localization--24-december-2026)). Player names stay as typed. A question an administrator adds without Hebrew is shown in English with a notice. No native Hebrew reader has reviewed the wording.
- The match reads the shared question bank at launch and resume. The current question remains frozen across an admin edit.
- This build was exercised on macOS with Java 23 targeting Java 17. The packaged JAR also ran on Temurin 17. Windows, Linux, a fresh Eclipse installation, physical audio output, assistive devices and manual play with four people were not verified.
