package model;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

/** The numbers of the statistics page for an ordinary match, counted from its recording. */
class RegularStatisticsTest {

    @Test
    void capturesHeroesAtHomeAndTheWinnerBelongToTheRightPlayer() {
        var seats = MatchStatistics.regular(7, RecordedMatch.withACapture());
        assertEquals(List.of("R7", "R7"), seats.stream().map(MatchStatistics.Seat::id).toList());
        assertEquals(List.of("Ana 1 won=true home=4 captures=1", "Ben 2 won=false home=0 captures=0"), seats.stream()
                .map(s -> s.name() + " " + s.seat() + " won=" + s.won() + " home=" + s.home() + " captures=" + s.captures())
                .toList());
    }

    @Test
    void rightAndWrongAnswersAreCountedApart() {
        var finished = RegularFixtures.finished(List.of("Ana", "Ben")).replay();
        var seat = MatchStatistics.regular(1, finished).get(0);
        assertEquals(List.of(1L, 0L), List.of(seat.right(), seat.wrong()));
        var frames = finished.frames().stream().map(RegularStatisticsTest::answeredWrongly).toList();
        var wrong = MatchStatistics.regular(1, new Replay(finished.board(), finished.players(), frames)).get(0);
        assertEquals(List.of(0L, 1L), List.of(wrong.right(), wrong.wrong()));
    }

    private static Replay.Frame answeredWrongly(Replay.Frame f) {
        if (f.answer() == null) return f;
        var question = f.answer().question();
        var answer = new Replay.Answer(question, (question.correctIndex() + 1) % 4, false);
        return new Replay.Frame(f.kind(), f.elapsedMillis(), f.turn(), f.currentPlayer(), f.phase(), f.dice(), f.extraRolls(),
                f.ultraBoostPending(), f.sixes(), f.positions(), f.ranking(), f.doubleBlocks(), f.messages(),
                f.motions(), answer, f.surprise(), f.opponentDie());
    }
}
