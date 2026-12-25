package model;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import model.ControllerCheckpointTest.Match;
import view.Messages;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.Timer;
import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The die of the "opponent backward" surprise: a human presses to roll it, a computer player rolls by itself. */
class SurpriseRollPressTest {
    private static final PlayerColor R = PlayerColor.RED, B = PlayerColor.BLUE;
    private static final int DRAW_OPPONENT_BACKWARD = 15;

    @ParameterizedTest
    @CsvSource({"HUMAN,false", "HUMAN,true", "EASY,false", "EASY,true"})
    void onlyAHumanIsAskedToRoll(AiLevel red, boolean cheetah, @TempDir Path dir) throws Exception {
        ControllerCheckpointTest.edt(frame -> {
            var m = Match.staged(dir, frame, Difficulty.MEDIUM, List.of(R, B), List.of(red, AiLevel.HUMAN), match -> {
                match.piece(R, 0).place(match.game.board(), 3);
                match.mark(R, 6, "surprise");
                match.piece(B, 0).place(match.game.board(), 13);
                match.requirePlain(B, 10);
            });
            m.pump.stop();
            if (cheetah) GameEngine.releaseCheetah(m.game, new Random(1));
            var windows = new ArrayList<String>();
            var rolledEarly = new boolean[1];
            var closer = new Timer(20, event -> {
                for (Window window : Window.getWindows()) {
                    if (!(window instanceof JDialog dialog) || !dialog.isShowing()) continue;
                    var roll = button(dialog, Messages.get("ROLL DICE  ⚄"));
                    if (roll != null) {
                        windows.add("roll");
                        rolledEarly[0] |= m.game.pendingOpponentBackwardSelection().isPresent()
                                || m.game.events().stream().anyMatch(line -> line.contains("The cheetah goes") || line.contains("The cheetah stays"));
                        roll.doClick(0);
                    } else {
                        windows.add("result");
                        dialog.dispose();
                    }
                    return;
                }
            });
            closer.start();
            try {
                m.dice.load(2, 1);                                // three squares, to the surprise
                if (red.automated()) m.aiCallback(); else m.controller.roll();
                m.dice.load(DRAW_OPPONENT_BACKWARD, 4);           // the surprise, then a die of five
                if (red.automated()) m.aiCallback(); else m.controller.selectPiece("red-0");
            } finally {
                closer.stop();
                m.close();
            }
            assertEquals(red.automated() ? List.of("result") : List.of("roll", "result"), windows);
            assertFalse(rolledEarly[0], "the die must wait for the press");
            if (cheetah) assertTrue(m.game.events().stream().anyMatch(line -> line.contains("The cheetah goes") || line.contains("The cheetah stays")));
            else assertEquals(5, m.game.pendingOpponentBackwardSelection().orElseThrow().die());
        });
        ControllerCheckpointTest.drain();
    }

    private static JButton button(Container root, String text) {
        for (Component child : root.getComponents()) {
            if (child instanceof JButton button && text.equals(button.getText())) return button;
            if (child instanceof Container inner) {
                JButton found = button(inner, text);
                if (found != null) return found;
            }
        }
        return null;
    }
}
