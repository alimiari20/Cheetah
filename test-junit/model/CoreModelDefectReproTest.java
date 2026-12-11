package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class CoreModelDefectReproTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    @Test
    void startRejectsInvalidRostersBeforeSelectingColorsOrLoadingABoard() {
        var colors = List.of(PlayerColor.RED, PlayerColor.BLUE);
        var tooMany = List.of("A", "B", "C", "D", "E");
        for (var names : java.util.Arrays.<List<String>>asList(null, List.of(), List.of("A"), tooMany)) {
            assertEquals("Choose 2 to 4 players", assertThrows(IllegalArgumentException.class,
                    () -> engine.start(Difficulty.EASY, names)).getMessage());
            assertEquals("Choose 2 to 4 players", assertThrows(IllegalArgumentException.class,
                    () -> engine.start(null, names, 0, colors)).getMessage());
        }
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void startPreservesDefaultNamesAndStarterRotation(Difficulty difficulty) {
        var names = java.util.Arrays.asList(null, "  ", "  Third  ");
        var game = engine.start(difficulty, names, 2);
        assertEquals("Third", game.current().name());
        assertEquals(game.players().get(1).color().label(), game.players().get(1).name());
        assertEquals(game.players().get(2).color().label(), game.players().get(2).name());
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void completingAMoveBeforeSelectingMustNotForfeitTheLegalRoll(Difficulty difficulty) {
        var game = game(difficulty);
        var replayMessages = new ArrayList<String>();
        game.observeReplay(replayMessages::add);
        engine.roll(game, dice(6));
        assertEquals(4, game.legalPieceIds().size());
        var before = snapshot(game);
        var recorded = List.copyOf(replayMessages);
        assertAll(
                () -> assertThrows(IllegalStateException.class, () -> engine.completeMove(game)),
                () -> assertEquals(before, snapshot(game), "Rejected completion must preserve dice and bonus"));
        assertEquals(recorded, replayMessages);
        engine.move(game, "red-0");
        engine.completeMove(game);
        assertEquals(game.board().start(PlayerColor.RED), game.findPiece("red-0").squareId(game.board()));
        assertEquals(PlayerColor.RED, game.current().color());
        assertEquals(GameSession.Phase.ROLL, game.phase());
        assertEquals(0, game.pendingExtraRolls(), "The legal completion makes the earned bonus available");
        engine.roll(game, dice(1));
        assertEquals(Set.of("red-0"), game.legalPieceIds());
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void noLegalMoveCanStillComplete(Difficulty difficulty) {
        var game = game(difficulty);
        engine.roll(game, dice(1));
        assertTrue(game.legalPieceIds().isEmpty());
        engine.pass(game);
        assertEquals(PlayerColor.BLUE, game.current().color());
        assertEquals(GameSession.Phase.ROLL, game.phase());
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void fourthCastleExitCanJoinAnExistingFriendlyStartStack(Difficulty difficulty) {
        var colors = List.of(PlayerColor.values());
        for (int starter = 0; starter < colors.size(); starter++) {
            var game = engine.start(difficulty, List.of("A", "B", "C", "D"), starter, colors);
            var player = game.current();
            player.pieces().subList(0, 3).forEach(piece -> piece.place(game.board(), 0));
            var fourth = player.pieces().get(3);
            engine.roll(game, dice(6));
            assertTrue(game.legalPieceIds().contains(fourth.id()));
            assertEquals(game.board().start(player.color()), engine.move(game, fourth.id()).squareId());
            assertTrue(player.pieces().stream().allMatch(piece -> piece.pathIndex() == 0));
            assertEquals(1, game.pendingExtraRolls());
            engine.completeMove(game);
            assertSame(player, game.current());
            assertEquals(GameSession.Phase.ROLL, game.phase());
        }
    }

    @Test
    void completingAQuestionArrivalMustNotDiscardAnOpenUnansweredQuestion() {
        var game = game(Difficulty.MEDIUM);
        var path = game.board().path(PlayerColor.RED);
        int index = IntStream.range(1, path.size() - 7)
                .filter(i -> "question".equals(game.board().cell(path.get(i)).symbol()))
                .findFirst().orElseThrow();
        var piece = game.findPiece("red-0");
        piece.place(game.board(), index - 1);
        engine.roll(game, dice(1));
        assertEquals(path.get(index), engine.move(game, piece.id()).squareId());
        var difficulty = engine.questionLandingDifficulty(game, piece.id());
        var q = new Question("audit", difficulty, "", "Question?", List.of("A", "B", "C", "D"), 0, "");
        var replayMessages = new ArrayList<String>();
        game.observeReplay(replayMessages::add);
        var onArrival = snapshot(game);
        assertThrows(IllegalStateException.class, () -> engine.completeMove(game));
        assertThrows(IllegalStateException.class, () -> engine.pass(game));
        assertEquals(onArrival, snapshot(game));
        assertTrue(replayMessages.isEmpty());
        var pending = engine.beginQuestion(game, piece.id(), q);
        var before = snapshot(game);
        assertAll(
                () -> assertThrows(IllegalStateException.class, () -> engine.completeMove(game)),
                () -> assertEquals(before, snapshot(game), "An unresolved question must hold the turn"),
                () -> assertDoesNotThrow(() -> game.submitAnswer(pending, 0), "The issued question must remain usable"));
        assertTrue(replayMessages.isEmpty());
        assertTrue(engine.applyPendingQuestion(game, piece.id(), pending).correct());
        var landed = game.board().cell(piece.squareId(game.board()));
        if ("surprise".equals(landed.symbol())) {
            engine.applySurprise(game, piece.id(), SurpriseOutcome.RETURN_TO_CASTLE, dice(1));
        } else if ("question".equals(landed.symbol()) && piece.pathIndex() != index) {
            answerIncorrectlyUntilOrdinary(game, piece);
        }
        engine.completeMove(game);
        assertEquals(PlayerColor.BLUE, game.current().color());
    }

    @Test
    void forcedMovementMustNotMoveAnOpponentsPieceInACompletedMatch(@TempDir Path directory) throws Exception {
        var game = game(Difficulty.EASY);
        var recorder = new ReplayRecorder(game, java.util.Map.of());
        var loser = game.findPiece("blue-0");
        loser.place(game.board(), 10);
        var winner = game.current();
        int last = game.board().path(winner.color()).size() - 1;
        winner.pieces().subList(0, 3).forEach(piece -> piece.place(game.board(), last));
        var fourth = winner.pieces().get(3);
        fourth.place(game.board(), last - 1);
        engine.roll(game, dice(1));
        engine.move(game, fourth.id());
        assertEquals(GameSession.Phase.FINISHED, game.phase());
        var history = new HistoryRepository(directory.resolve("history.csv"));
        var entry = history.save(game);
        var replays = new ReplayRepository(history);
        var replay = recorder.complete();
        replays.save(entry, replay);
        var historyBytes = Files.readAllBytes(directory.resolve("history.csv"));
        Path sidecar = history.replayDirectory().resolve(entry.gameId() + ".replay.gz");
        var replayBytes = Files.readAllBytes(sidecar);
        var messages = new ArrayList<String>();
        game.observeReplay(messages::add);
        var before = snapshot(game);
        assertThrows(IllegalStateException.class, () -> engine.beginOpponentEffect(game, loser.id()));
        assertEquals(0, game.temporaryEffectDepth());
        assertEquals(before, snapshot(game), "An opponent effect cannot reopen the completed match");
        assertEquals(0, engine.shiftPiece(game, loser, 1).steps());
        assertEquals(before, snapshot(game), "A completed match must stay frozen");
        assertEquals(0, engine.moveBackward(game, loser, 1).steps());
        assertEquals(before, snapshot(game));
        assertTrue(messages.isEmpty());
        assertArrayEquals(historyBytes, Files.readAllBytes(directory.resolve("history.csv")));
        assertArrayEquals(replayBytes, Files.readAllBytes(sidecar));
        assertEquals(replay.frames(), replays.load(entry).orElseThrow().frames());
    }

    private void answerIncorrectlyUntilOrdinary(GameSession game, Piece piece) {
        while ("question".equals(game.board().cell(piece.squareId(game.board())).symbol())) {
            var q = new Question("follow-up", engine.questionLandingDifficulty(game, piece.id()),
                    "", "Question?", List.of("A", "B", "C", "D"), 0, "");
            var pending = engine.beginQuestion(game, piece.id(), q);
            int origin = piece.pathIndex();
            game.submitAnswer(pending, 1);
            engine.applyPendingQuestion(game, piece.id(), pending);
            if (piece.pathIndex() == origin) return;
        }
        if ("surprise".equals(game.board().cell(piece.squareId(game.board())).symbol())) {
            engine.applySurprise(game, piece.id(), SurpriseOutcome.RETURN_TO_CASTLE, dice(1));
        }
    }

    private GameSession game(Difficulty difficulty) {
        return engine.start(difficulty, List.of("Red", "Blue"), 0, List.of(PlayerColor.RED, PlayerColor.BLUE));
    }

    private static Random dice(int face) {
        return new Random() {
            private boolean first = true;
            @Override public int nextInt(int bound) {
                int result = first ? face - 1 : 1;
                first = false;
                return result;
            }
        };
    }

    private static List<?> snapshot(GameSession game) {
        return java.util.Arrays.asList(game.currentIndex(), game.phase(), game.turn(), game.dice(),
                Set.copyOf(game.legalPieceIds()), game.pendingExtraRolls(), game.isUltraNextRoll(),
                game.consecutiveSixes(), game.temporaryEffectDepth(), game.isSurpriseRollInProgress(),
                game.pendingOpponentBackwardSelection(), game.status(),
                List.copyOf(game.ranking()), List.copyOf(game.events()),
                game.players().stream().map(Player::finishedCount).toList(),
                game.players().stream().map(player -> game.hasSkippedTurn(player.color())).toList(),
                game.players().stream().flatMap(p -> p.pieces().stream())
                        .map(p -> List.of(p.id(), p.state(), p.pathIndex())).toList());
    }
}
