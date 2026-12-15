package model;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static model.PlayerColor.*;
import static org.junit.jupiter.api.Assertions.*;

/** Raghad Tarabeh / Iteration 3: recording a game, saving its replay and opening it again (bonus, SRS 3.2.8). */
class ReplayFileTest {
    @TempDir Path folder;
    private final GameEngine engine = new GameEngine(new BoardRepository());
    private Path csv;
    private HistoryRepository history;
    private ReplayRepository replays;
    private GameSession game;
    private Replay replay;
    private HistoryRepository.Entry entry;

    /** Red leaves the castle with a six, moves three squares, Blue cannot move, and then Red finishes. */
    @BeforeEach
    void playAndSaveAShortGame() throws IOException {
        csv = folder.resolve("history.csv");
        history = new HistoryRepository(csv);
        replays = new ReplayRepository(history);
        game = engine.start(Difficulty.EASY, List.of("Red", "Blue"), 0, List.of(RED, BLUE));
        var recorder = new ReplayRecorder(game, Map.of(BLUE, AiLevel.HARD));
        assertThrows(IllegalStateException.class, recorder::complete, "an unfinished game has no replay");
        for (int face : new int[]{6, 3}) {
            recorder.roll(engine.roll(game, die(face)));
            engine.move(game, "red-0");
            recorder.record(Replay.Kind.MOVE);
            engine.completeMove(game);
            recorder.record(Replay.Kind.TURN);
        }
        recorder.roll(engine.roll(game, die(2)));
        engine.pass(game);
        recorder.record(Replay.Kind.PASS);
        for (Piece piece : game.findPlayer(RED).pieces()) engine.finishPieceDirectly(game, piece);
        recorder.record(Replay.Kind.MOVE);
        replay = recorder.complete();
        entry = history.save(game);
        replays.save(entry, replay);
    }

    // UT-RT-73
    @Test
    void everyEventIsRecordedInTheOrderItHappened() {
        assertEquals(List.of(Replay.Kind.START, Replay.Kind.ROLL, Replay.Kind.MOVE, Replay.Kind.TURN,
                Replay.Kind.ROLL, Replay.Kind.MOVE, Replay.Kind.TURN, Replay.Kind.ROLL, Replay.Kind.PASS,
                Replay.Kind.MOVE, Replay.Kind.FINISH), replay.frames().stream().map(Replay.Frame::kind).toList());
        assertEquals(List.of(6, 3, 2), replay.frames().stream().filter(f -> f.kind() == Replay.Kind.ROLL)
                .map(f -> f.dice().regular()).toList());
    }

    // UT-RT-74
    @Test
    void aSavedReplayOpensWithTheSameEventsAndPlayers() {
        var loaded = replays.load(entry).orElseThrow();
        assertEquals(replay.frames(), loaded.frames());
        assertEquals(replay.players(), loaded.players());
        assertEquals(AiLevel.HARD, loaded.players().get(1).control());
    }

    // UT-RT-75
    @Test
    void everyStepShowsTheBoardAsItWasThen() {
        assertEquals(-1, red0At(0), "start: in the castle");
        assertEquals(0, red0At(2), "after the six: on the start square");
        assertEquals(3, red0At(5), "after the three");
        assertTrue(replay.project(0).ranking().isEmpty());
        assertEquals(List.of(RED, BLUE), replay.project(replay.frames().size() - 1).ranking());
        assertEquals(-1, red0At(0), "going back to the first event");
    }

    // UT-RT-76
    @Test
    void watchingAReplayChangesNeitherTheGameNorTheHistory() throws IOException {
        String before = Files.readString(csv);
        var events = List.copyOf(game.events());
        var loaded = replays.load(entry).orElseThrow();
        for (int i = 0; i < loaded.frames().size(); i++) loaded.project(i).findPiece("red-0").place(loaded.board(), 1);
        assertEquals(before, Files.readString(csv));
        assertEquals(1, history.readEntries().size());
        assertEquals(events, game.events());
        assertEquals(Piece.State.FINISHED, game.findPiece("red-0").state());
    }

    // UT-RT-77
    @Test
    void aMissingReplayFileIsNotOfferedAndDoesNotFail() throws IOException {
        assertEquals(java.util.Set.of(entry.gameId()), replays.available(history.readEntries()));
        Files.delete(file());
        assertTrue(replays.available(history.readEntries()).isEmpty());
        assertTrue(replays.load(entry).isEmpty());
        assertEquals(List.of(entry), history.readEntries(), "the result of the game is still there");
    }

    // UT-RT-78
    @Test
    void aDamagedReplayFileIsRejectedAndTheHistoryIsKept() throws IOException {
        byte[] good = Files.readAllBytes(file());
        String before = Files.readString(csv);
        for (byte[] bad : List.of(new byte[0], "broken".getBytes(), Arrays.copyOf(good, good.length / 2))) {
            Files.write(file(), bad);
            assertTrue(replays.load(entry).isEmpty(), bad.length + " bytes");
        }
        assertEquals(before, Files.readString(csv));
        Files.write(file(), good);
        assertTrue(replays.load(entry).isPresent());
    }

    private int red0At(int frame) { return replay.project(frame).findPiece("red-0").pathIndex(); }

    private Path file() { return history.replayDirectory().resolve(entry.gameId() + ".replay.gz"); }

    private static Random die(int face) {
        return new Random() {
            @Override public int nextInt(int bound) { return face - 1; }
        };
    }
}
