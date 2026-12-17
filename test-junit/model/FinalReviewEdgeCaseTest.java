package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.*;

import static model.PlayerColor.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Edge cases and regression checks from the final review of Iterations 1-3 (items F01-F21).
 * F02 (Double Block + 6) and F05 (Lose Next Turn + 6) wait for the TA's answer and are not pinned here.
 * Raghad Tarabeh, Iteration 3.
 */
class FinalReviewEdgeCaseTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    private GameSession game(Difficulty difficulty, int players) {
        return engine.start(difficulty, List.of("Red", "Blue", "Green", "Yellow").subList(0, players), 0,
                List.of(RED, BLUE, GREEN, YELLOW).subList(0, players));
    }

    /** Stub random: the given values in order, then the last one again. */
    private static Random values(int... draws) {
        return new Random() {
            private int next;
            @Override public int nextInt(int bound) {
                return Math.min(draws[Math.min(next++, draws.length - 1)], bound - 1);
            }
        };
    }

    private static int indexOf(Piece piece, Board board, String square) {
        return piece.route(board).indexOf(square);
    }

    // FR-01 (F01)
    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void aPieceSharingAProtectedSquareWithOpponentsStaysSelectable(Difficulty difficulty) {
        List<String> track = game(difficulty, 4).board().path(RED);
        int checked = 0;
        for (int at = 1; at < track.size() - 7; at++) {
            for (int opponents = 1; opponents <= 2; opponents++) {
                for (int roll = 1; roll <= 6; roll++) {
                    var game = game(difficulty, 4);
                    Board board = game.board();
                    if (!board.isSafe(track.get(at))) continue;
                    Piece red = game.findPiece("red-0");
                    red.place(board, at);
                    for (int k = 0; k < opponents; k++) {
                        Piece blue = game.findPlayer(BLUE).pieces().get(k);
                        blue.place(board, indexOf(blue, board, track.get(at)));
                    }
                    game.dice(new DiceRoll(roll, 1, 1, roll, false));
                    boolean blockAhead = GameEngine.opponentDoubleBlocks(game, RED).contains(track.get(at + 1));
                    assertEquals(!blockAhead, engine.calculateLegalMoves(game).contains(red.id()),
                            difficulty + " square " + at + " with " + opponents + " opponent piece(s), roll " + roll);
                    checked++;
                }
            }
        }
        assertTrue(checked > 0, "the track has protected squares");
    }

    // FR-02 (F01, on the board itself)
    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void clickingTheRedHeroOnASharedProtectedSquareSelectsIt(Difficulty difficulty) throws Exception {
        for (int opponents = 1; opponents <= 3; opponents++) {
            var game = game(difficulty, 4);
            Board board = game.board();
            List<String> track = board.path(RED);
            int at = 1;
            while (!board.isSafe(track.get(at))) at++;
            Piece red = game.findPiece("red-0");
            red.place(board, at);
            for (int k = 0; k < opponents; k++) {
                Piece other = game.players().get(1 + k).pieces().get(0);
                other.place(board, indexOf(other, board, track.get(at)));
            }
            game.dice(new DiceRoll(3, 1, 1, 3, false));
            game.mutableLegalMoves().addAll(engine.calculateLegalMoves(game));
            game.phase(GameSession.Phase.SELECT_PIECE);

            var panel = new view.BoardPanel();
            panel.setSession(game);
            panel.setSize(710, 710);
            List<String> selected = new ArrayList<>();
            panel.setOnSelect(selected::add);
            BufferedImage image = new BufferedImage(710, 710, BufferedImage.TYPE_INT_ARGB);
            var graphics = image.createGraphics();
            panel.paint(graphics);
            graphics.dispose();

            double[] centre = hitCentre(panel, red.id());
            panel.dispatchEvent(new MouseEvent(panel, MouseEvent.MOUSE_CLICKED, 0, 0,
                    (int) Math.round(centre[0]), (int) Math.round(centre[1]), 1, false, MouseEvent.BUTTON1));
            assertEquals(List.of(red.id()), selected, difficulty + " with " + opponents + " opponent piece(s)");
        }
    }

    // FR-12 (F01, crowded square): two own pieces plus up to three opponents on one protected square,
    // at a small, a normal and a large board size. Every hero shows and every legal red piece can be clicked.
    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void everyLegalPieceOnACrowdedProtectedSquareCanBeClicked(Difficulty difficulty) throws Exception {
        for (int size : new int[]{520, 710, 1400}) {
            for (int opponents = 1; opponents <= 3; opponents++) {
                var game = game(difficulty, 4);
                Board board = game.board();
                List<String> track = board.path(RED);
                int at = 1;
                while (!board.isSafe(track.get(at))) at++;
                game.findPiece("red-0").place(board, at);
                game.findPiece("red-1").place(board, at);
                for (int k = 0; k < opponents; k++) {
                    Piece other = game.players().get(1 + k).pieces().get(0);
                    other.place(board, indexOf(other, board, track.get(at)));
                }
                game.dice(new DiceRoll(3, 1, 1, 3, false));
                game.mutableLegalMoves().addAll(engine.calculateLegalMoves(game));
                game.phase(GameSession.Phase.SELECT_PIECE);
                assertTrue(game.legalPieceIds().containsAll(List.of("red-0", "red-1")));

                var panel = new view.BoardPanel();
                panel.setSession(game);
                panel.setSize(size, size);
                List<String> selected = new ArrayList<>();
                panel.setOnSelect(selected::add);
                BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
                var graphics = image.createGraphics();
                panel.paint(graphics);
                graphics.dispose();

                for (String id : List.of("red-0", "red-1")) {
                    selected.clear();
                    double[] centre = hitCentre(panel, id);
                    panel.dispatchEvent(new MouseEvent(panel, MouseEvent.MOUSE_CLICKED, 0, 0,
                            (int) Math.round(centre[0]), (int) Math.round(centre[1]), 1, false, MouseEvent.BUTTON1));
                    assertEquals(List.of(id), selected,
                            difficulty + ", size " + size + ", 2 red + " + opponents + " opponent piece(s), clicked " + id);
                }
            }
        }
    }

    private static double[] hitCentre(Object panel, String id) throws ReflectiveOperationException {
        var field = panel.getClass().getDeclaredField("hitTargets");
        field.setAccessible(true);
        for (Object hit : (List<?>) field.get(panel)) {
            var type = hit.getClass();
            var hitId = type.getDeclaredMethod("id");
            var x = type.getDeclaredMethod("x");
            var y = type.getDeclaredMethod("y");
            hitId.setAccessible(true);
            x.setAccessible(true);
            y.setAccessible(true);
            if (id.equals(hitId.invoke(hit))) return new double[]{(double) x.invoke(hit), (double) y.invoke(hit)};
        }
        throw new AssertionError("no click area for " + id);
    }

    // FR-03 (F03)
    @Test
    void aPieceThatDoesNotMoveCapturesNobody() {
        var game = game(Difficulty.EASY, 2);
        Board board = game.board();
        List<String> track = board.path(RED);
        int at = 3;
        while (board.isSafe(track.get(at)) || board.isSafe(track.get(at + 1))) at++;
        Piece red = game.findPiece("red-0");
        Piece lonely = game.findPiece("blue-0");
        red.place(board, at);
        lonely.place(board, indexOf(lonely, board, track.get(at)));       // staged: they share an unprotected square
        for (int k = 1; k <= 2; k++) {                                     // a blue Double Block right ahead
            Piece blocker = game.findPiece("blue-" + k);
            blocker.place(board, indexOf(blocker, board, track.get(at + 1)));
        }

        var shift = engine.shiftPiece(game, red, 3);

        assertEquals(0, shift.steps());
        assertEquals(List.of(), shift.captures());
        assertEquals(Piece.State.TRACK, lonely.state());
    }

    // FR-04 (F03 regression: a real shift still captures)
    @Test
    void aPieceThatMovesStillCapturesALonePieceWhereItLands() {
        var game = game(Difficulty.EASY, 2);
        Board board = game.board();
        List<String> track = board.path(RED);
        int at = 3;
        while (board.isSafe(track.get(at + 2))) at++;
        Piece red = game.findPiece("red-0");
        Piece victim = game.findPiece("blue-0");
        red.place(board, at);
        victim.place(board, indexOf(victim, board, track.get(at + 2)));

        var shift = engine.shiftPiece(game, red, 2);

        assertEquals(2, shift.steps());
        assertEquals(1, shift.captures().size());
        assertEquals(Piece.State.CASTLE, victim.state());
    }

    // FR-05 (F04)
    @Test
    void aMissingDifficultyIsRejectedWithAClearMessage() {
        var error = assertThrows(IllegalArgumentException.class,
                () -> engine.startNewGame(null, List.of("A", "B"), 0, List.of(RED, BLUE), new Random(1)));
        assertEquals("Choose a difficulty", error.getMessage());
    }

    @Test
    void aMissingDifficultyIsRejectedWithAClearMessageOnTheStaticBoard() {
        var error = assertThrows(IllegalArgumentException.class,
                () -> engine.start(null, List.of("A", "B"), 0, List.of(RED, BLUE)));
        assertEquals("Choose a difficulty", error.getMessage());
    }

    @Test
    void aMissingRandomSourceIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> engine.startNewGame(Difficulty.EASY, List.of("A", "B"), 0, List.of(RED, BLUE), null));
    }

    @Test
    void aMissingPlayerListIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> engine.start(Difficulty.EASY, null));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 5})
    void aWrongNumberOfPlayersIsRejected(int players) {
        var names = Collections.nCopies(players, "A");
        assertThrows(IllegalArgumentException.class, () -> engine.start(Difficulty.EASY, names));
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 2})
    void aStarterWhoIsNotInTheGameIsRejected(int starter) {
        assertThrows(IllegalArgumentException.class,
                () -> engine.start(Difficulty.EASY, List.of("A", "B"), starter, List.of(RED, BLUE)));
    }

    @Test
    void twoPlayersWithTheSameColourAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> engine.start(Difficulty.EASY, List.of("A", "B"), 0, List.of(RED, RED)));
    }

    @Test
    void aMissingColourIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> engine.start(Difficulty.EASY, List.of("A", "B"), 0, Arrays.asList(RED, null)));
    }

    @Test
    void aPlayerWithoutANameGetsTheColourName() {
        var game = engine.start(Difficulty.EASY, Arrays.asList("A", null), 0, List.of(RED, BLUE));
        assertEquals("Blue", game.players().get(1).name());
    }

    // FR-06 (F08)
    @Test
    void aSurpriseUltraBoostRollCanMoveAnotherPieceWhenTheTriggerIsStuck() {
        var game = game(Difficulty.EASY, 2);
        Board board = game.board();
        List<String> track = board.path(RED);
        Piece trigger = game.findPiece("red-0");
        Piece free = game.findPiece("red-1");
        trigger.place(board, 10);
        free.place(board, 20);
        for (int k = 0; k < 2; k++) {
            Piece blocker = game.findPiece("blue-" + k);
            blocker.place(board, indexOf(blocker, board, track.get(11)));
        }
        game.scheduleUltraBoost();

        var roll = engine.roll(game, values(2, 1));

        assertTrue(roll.ultraBoost());
        assertEquals(Set.of(free.id()), game.legalPieceIds());
    }

    // FR-07 (F12)
    @Test
    void aBoostTimesZeroOnlyMovesHomeLaneAndCastlePieces() {
        var game = game(Difficulty.MEDIUM, 2);
        Board board = game.board();
        List<String> track = board.path(RED);
        Piece onTrack = game.findPiece("red-0");
        Piece onHomeLane = game.findPiece("red-1");
        onTrack.place(board, 10);
        onHomeLane.place(board, track.size() - 6);
        assertEquals(Piece.State.HOME, onHomeLane.state());

        game.dice(new DiceRoll(3, 1, 0, 0, false));
        assertEquals(Set.of(onHomeLane.id()), engine.calculateLegalMoves(game), "home lane uses the regular die only");

        game.dice(new DiceRoll(6, 1, 0, 0, false));
        assertEquals(Set.of("red-2", "red-3"), engine.calculateLegalMoves(game),
                "a 6 still leaves the castle; the home-lane piece needs exactly 5");
    }

    // FR-08 (F11)
    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void questionAndSurpriseSquaresAreNeverOnAHomeLane(Difficulty difficulty) {
        for (long seed = 0; seed < 60; seed++) {
            Board board = engine.startNewGame(difficulty, List.of("A", "B", "C", "D"), 0,
                    List.of(PlayerColor.values()), new Random(seed)).board();
            Set<String> homeLanes = new HashSet<>();
            for (PlayerColor color : PlayerColor.values()) homeLanes.addAll(board.home(color));
            for (var cell : board.cells()) {
                if ("question".equals(cell.symbol()) || "surprise".equals(cell.symbol())) {
                    assertFalse(homeLanes.contains(cell.id()), difficulty + " seed " + seed + " " + cell.id());
                }
            }
        }
    }

    // FR-09 (F13, F14)
    @Test
    void endingTheMatchWithASixLeavesNoRollOrMoveWaiting() {
        var game = game(Difficulty.EASY, 2);
        Board board = game.board();
        for (int k = 0; k < 3; k++) engine.finishPieceDirectly(game, game.findPiece("red-" + k));
        Piece last = game.findPiece("red-3");
        last.place(board, board.path(RED).size() - 7);                    // exactly 6 squares to the centre

        engine.roll(game, values(5));                                       // a regular 6 earns an extra roll
        assertEquals(1, game.pendingExtraRolls());
        game.scheduleUltraBoost();
        assertTrue(engine.move(game, last.id()).finished());

        assertEquals(GameSession.Phase.FINISHED, game.phase());
        assertEquals(List.of(RED, BLUE), game.ranking());
        assertEquals(0, game.pendingExtraRolls());
        assertFalse(game.isUltraNextRoll());
        assertTrue(game.legalPieceIds().isEmpty());
        assertDoesNotThrow(() -> engine.completeMove(game), "nothing is left to complete");
    }

    // FR-10 (F09, F10, F13): full random games, played the way GameController plays them
    @Test
    void randomFullGamesFinishWithoutLoopsOrLeftovers() {
        for (int n = 0; n < 150; n++) {
            Random random = new Random(7_000 + n);
            Difficulty difficulty = Difficulty.values()[n % 3];
            int players = 2 + (n / 3) % 3;
            var game = engine.startNewGame(difficulty, List.of("A", "B", "C", "D").subList(0, players), 0,
                    Arrays.asList(PlayerColor.values()).subList(0, players), random);
            String where = difficulty + " players=" + players + " game " + n;
            int actions = 0;
            while (game.phase() != GameSession.Phase.FINISHED) {
                assertTrue(++actions < 100_000, "stuck or looping: " + where);
                assertFalse(game.current().hasFinished(), "a finished player has the turn: " + where);
                if (game.phase() == GameSession.Phase.ROLL) {
                    if (!game.isUltraNextRoll() && random.nextInt(150) == 0) engine.timeOut(game);
                    else engine.roll(game, random);
                } else if (game.legalPieceIds().isEmpty()) {
                    engine.pass(game);
                } else {
                    List<String> legal = new ArrayList<>(game.legalPieceIds());
                    String id = legal.get(random.nextInt(legal.size()));
                    var move = engine.move(game, id);
                    if (resolve(game, id, move.squareId(), random)) chooseOpponent(game, random, 0);
                    else engine.completeMove(game);
                }
            }
            assertEquals(players, game.ranking().size(), where);
            assertEquals(0, game.pendingExtraRolls(), where);
            assertFalse(game.isUltraNextRoll(), where);
            assertFalse(game.hasTemporaryEffectPlayer(), where);
            assertTrue(game.pendingOpponentBackwardSelection().isEmpty(), where);
        }
    }

    /** Mirrors GameController.resolveSpecial; true when an Opponent Backward selection is open. */
    private boolean resolve(GameSession game, String pieceId, String square, Random random) {
        int chain = 0;
        while (square != null && game.phase() != GameSession.Phase.FINISHED) {
            assertTrue(++chain < 60, "chain of special squares does not end");
            Piece piece = game.findPiece(pieceId);
            if (piece.state() == Piece.State.CASTLE || piece.state() == Piece.State.FINISHED) return false;
            var cell = game.board().cell(square);
            String next = null;
            if ("question".equals(cell.symbol())) {
                Difficulty level = engine.questionLandingDifficulty(game, pieceId);
                var pending = engine.beginQuestion(game, pieceId,
                        new Question("q", level, "", "Q", List.of("A", "B", "C", "D"), 0, ""));
                game.submitAnswer(pending, random.nextInt(2));
                try {
                    engine.applyPendingQuestion(game, pieceId, pending);
                } finally {
                    game.cancelQuestion(pending);
                }
                Piece moved = game.findPiece(pieceId);
                if (moved.state() != Piece.State.CASTLE && moved.state() != Piece.State.FINISHED
                        && !moved.squareId(game.board()).equals(square)) next = moved.squareId(game.board());
            } else if ("surprise".equals(cell.symbol())) {
                SurpriseOutcome outcome = SurpriseOutcome.draw(random);
                if (outcome == SurpriseOutcome.OPPONENT_BACKWARD) {
                    engine.beginOpponentBackward(game, pieceId, random);
                    return game.pendingOpponentBackwardSelection().isPresent();
                }
                var feedback = engine.applySurprise(game, pieceId, outcome, random);
                if (feedback.landingSquare() != null && !feedback.landingSquare().equals(square)) {
                    next = feedback.landingSquare();
                }
            }
            square = next;
        }
        return false;
    }

    /** Mirrors GameController.resolveOpponentSelection. */
    private void chooseOpponent(GameSession game, Random random, int depth) {
        assertTrue(depth < 30, "opponent effects do not end");
        List<String> targets = new ArrayList<>(game.pendingOpponentBackwardSelection().orElseThrow().targets());
        String target = targets.get(random.nextInt(targets.size()));
        var result = engine.applyOpponentBackward(game, target);
        if (result.steps() != 0 && result.squareId() != null) {
            String symbol = game.board().cell(result.squareId()).symbol();
            if ("question".equals(symbol) || "surprise".equals(symbol)) {
                engine.beginOpponentEffect(game, target);
                if (resolve(game, target, result.squareId(), random)) {
                    chooseOpponent(game, random, depth + 1);
                    return;
                }
            }
        }
        engine.completeMove(game);
    }

    // FR-11 (F21)
    @Test
    void aReplayKeepsTheQuestionInBothLanguages(@TempDir Path directory) throws Exception {
        var game = game(Difficulty.EASY, 2);
        var recorder = new ReplayRecorder(game, new EnumMap<>(Map.of(RED, AiLevel.HUMAN, BLUE, AiLevel.HUMAN)));
        var question = new Question("q1", Difficulty.EASY, "QA", "What is a code review?",
                List.of("A1", "A2", "A3", "A4"), 1, "Because",
                new QuestionTranslation("מהי סקירת קוד?", List.of("ת1", "ת2", "ת3", "ת4"), "כי"));
        recorder.record(Replay.Kind.QUESTION, null, new Replay.Answer(question, 1, true), null, 0);
        for (Piece piece : game.findPlayer(RED).pieces()) engine.finishPieceDirectly(game, piece);
        recorder.record(Replay.Kind.TURN);
        var history = new HistoryRepository(directory.resolve("history.csv"));
        var entry = history.save(game);
        var replays = new ReplayRepository(history);

        replays.save(entry, recorder.complete());
        var answer = replays.load(entry).orElseThrow().frames().stream()
                .map(Replay.Frame::answer).filter(Objects::nonNull).findFirst().orElseThrow();

        assertEquals("What is a code review?", answer.question().prompt(false));
        assertEquals(List.of("A1", "A2", "A3", "A4"), answer.question().answers(false));
        assertEquals("מהי סקירת קוד?", answer.question().prompt(true));
        assertEquals(List.of("ת1", "ת2", "ת3", "ת4"), answer.question().answers(true));
        assertEquals("כי", answer.question().rationale(true));
        assertEquals(1, answer.selected());
    }
}
