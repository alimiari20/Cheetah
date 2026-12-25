# Cheetah Ludo — MVC architecture (GUI edition)

**Model** (pure Java) → `src/model`: boards, dice, players, GameSession, GameEngine, exact-finish, capture, double-block, special-square rules and question DTOs.

**Controller** (Swing event orchestration) → `src/controller/GameController.java`: subscribes to GameFrame.Actions; chooses screen flow, handles dialog results, delegates move/turn rules to GameEngine, delegates file storage to repositories, refreshes view after state changes.

**View** (Swing only) → `src/view`: GameFrame hosts a CardLayout of main menu, setup, game board, history and administration; separate FirstPlayerDialog and QuestionDialog are modal; `BoardPanel` paints the state and emits piece-ID selections; Theme/UiKit share visual components.

**Repositories** → `src/model` (HistoryRepository, QuestionRepository): HistoryRepository saves/results/exports local history; QuestionRepository persists editable question bank and enforces 30-question minimum.

**Between the layers**: `model/ScreenThread` is what the model may know about the drawing thread, and `view/SwingThread` supplies it. `model/SavedSettings` keeps the preferences and their copy in the database the same, so the view never opens the database. SQL is written only in `src/database`. `test-junit/com/cheetahludo/ArchitectureTest.java` checks these rules on every run.

## A typical move

1. Player clicks Roll in `GameFrame`.
2. View dispatches action to `GameController.roll()`.
3. Controller calls `GameEngine.roll(session,random)`.
4. Model calculates dice and legal piece IDs.
5. Controller calls `view.render(session)`.
6. Player clicks a highlighted token in BoardPanel, which emits its piece ID.
7. Controller calls GameEngine.move, optionally presents QuestionDialog or Surprise, completes move and refreshes.

Rendering methods never decide if a move is legal. GameEngine never draws the board or imports Swing. File persistence remains separate from engine logic. Local question editing loads into a new game through QuestionBank.

## Running

Java 17+, import into Eclipse and run `src/com/cheetahludo/Main.java`. Running `--check` intentionally prints diagnostics instead of showing the GUI. See root README.

## Ludo 13

The [team mode guide](ludo13/README.md) describes the additional GameFrame card, turn lifecycle, storage, replay, and verification. GameController and GameEngine continue to run Regular Ludo. D13Mode coordinates team play using the same board renderer and question dialog. TeamMatch owns persistence metadata and D13Game computes legal actions.

### Results and recovery

HistoryPage keeps regular and team rows in separate model ranges. A date sorter presents a single completion timeline and converts selections back into model rows before replay. MatchStatistics reads the regular recording from SQLite first and decodes without repairing files. It folds completed team frame counters by immutable seat. Display names are labels. A shared victory creates two winning seat results and one team win.

TeamMatch freezes the current question, controller map, membership and turn state. MatchStore checks the result against actual home positions, then commits a revision and checkpoint atomically. Reads compare the final revision and winner against team_matches. The latest verified journal frame survives damage to the redundant checkpoint. Invalid journal data causes an error. Replay uses the saved state and never advances the live match. FamilySettings shares Theme preferences and ProfileSync with the original game.
