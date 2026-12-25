package view;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.swing.*;
import model.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

/** The film that teaches the game, and the page on which a capture can be watched from every side. */
class TutorialScreenTest {
    @TempDir Path home;
    private final TutorialScript script = new TutorialScript();
    private ScreenPlayer player;

    @BeforeEach
    void openTheGame() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        player = new ScreenPlayer(home);
    }

    @AfterEach
    void closeTheGame() throws Exception {
        if (player != null) player.close();
    }

    @Test
    void everySceneTellsItsTextInBothLanguages() throws Exception {
        openTutorial();
        for (boolean hebrew : new boolean[] {false, true}) {
            ScreenPlayer.get(() -> { Messages.apply(hebrew); return null; });
            int at = 0;
            for (var shot : script.shots()) {
                int middle = at + shot.duration() / 2;
                ScreenPlayer.get(() -> { timeline().setValue(middle); return null; });
                var texts = ScreenPlayer.get(player::texts);
                assertTrue(texts.contains(shot.caption().in(hebrew)), "at " + middle + " " + texts);
                assertTrue(texts.contains(script.chapters().get(shot.chapter()).in(hebrew)));
                at += shot.duration();
            }
            assertEquals(script.duration(), at);
        }
    }

    @Test
    void theChaptersAreOneStepOrOneChoiceAway() throws Exception {
        openTutorial();
        int last = script.chapters().size() - 1;
        assertFalse(player.offers("Previous chapter"));
        for (int chapter = 1; chapter <= last; chapter++) {
            player.press("Next chapter");
            int start = script.chapterStart(chapter);
            player.await("chapter " + chapter, () -> timeline().getValue() == start);
        }
        assertFalse(player.offers("Next chapter"));
        player.press("Previous chapter");
        player.await("the chapter before", () -> timeline().getValue() == script.chapterStart(last - 1));
        ScreenPlayer.get(() -> { chapters().setSelectedIndex(2); return null; });
        assertEquals(script.chapterStart(2), ScreenPlayer.get(() -> timeline().getValue()));
        player.press("Restart");
        player.await("the beginning", () -> timeline().getValue() == 0);
    }

    @Test
    void theHeroesOfASceneMoveWhileItPlays() throws Exception {
        openTutorial();
        int at = 0, moving = 0, capturing = 0;
        for (var shot : script.shots()) {
            if (shot.move() != null) {
                Set<Integer> pictures = new HashSet<>();
                for (int part = 0; part < 12; part++) pictures.add(picture(at + shot.duration() * part / 12));
                assertTrue(pictures.size() > 3, "the board stands still in: " + shot.caption().english());
                moving++;
                if (shot.move().captured() >= 0) capturing++;
            }
            at += shot.duration();
        }
        assertTrue(moving > 3 && capturing > 0);
    }

    @Test
    void theBoardEndsEverySceneWhereTheStorySays() throws Exception {
        openTutorial();
        int at = 0;
        for (var shot : script.shots()) {
            at += shot.duration();
            if (shot.move() == null) continue;
            int end = at - 1;
            ScreenPlayer.get(() -> { timeline().setValue(end); return null; });
            var field = BoardPanel.class.getDeclaredField("session");
            field.setAccessible(true);
            assertEquals(positions(shot.project(true)), positions((GameSession) field.get(board())), shot.caption().english());
        }
    }

    @Test
    void theFilmRunsPausesAndCloses() throws Exception {
        openTutorial();
        int start = script.chapterStart(2);
        ScreenPlayer.get(() -> { timeline().setValue(start); return null; });
        player.press("Play");
        player.await("the film", () -> timeline().getValue() > start + 100);
        player.press("Pause");
        player.await("the pause", () -> player.offers("Play"));
        int paused = ScreenPlayer.get(() -> timeline().getValue());
        Thread.sleep(150);
        assertEquals(paused, ScreenPlayer.get(() -> timeline().getValue()));
        player.press("Close");
        player.await("the menu", () -> !player.dialogOpen());
    }

    @Test
    void aCaptureCanBeWatchedWithEveryBoardAndFromEverySide() throws Exception {
        openCaptureLab();
        for (Difficulty difficulty : Difficulty.values()) for (var direction : CaptureScenario.Direction.values()) {
            ScreenPlayer.get(() -> {
                box(Difficulty.class).setSelectedItem(difficulty);
                box(CaptureScenario.Direction.class).setSelectedItem(direction);
                return null;
            });
            GameSession shown = shownSession();
            assertEquals(difficulty, shown.difficulty());
            assertEquals(2, shown.players().stream().flatMap(p -> p.pieces().stream())
                    .filter(piece -> piece.state() == Piece.State.TRACK).count(), "one attacker and one defender");
        }
    }

    @Test
    void nobodyCapturesTheirOwnColour() throws Exception {
        openCaptureLab();
        var colours = ScreenPlayer.get(() -> boxes().stream().filter(b -> b.getItemAt(0) instanceof PlayerColor).toList());
        for (PlayerColor attacker : PlayerColor.values()) {
            ScreenPlayer.get(() -> { colours.get(0).setSelectedItem(attacker); return null; });
            assertEquals(3, colours.get(1).getItemCount());
            for (int i = 0; i < 3; i++) assertNotEquals(attacker, colours.get(1).getItemAt(i));
            assertEquals(attacker, shownSession().current().color());
        }
    }

    @Test
    void afterTheCaptureTheDefenderIsInItsCastle() throws Exception {
        openCaptureLab();
        player.press("Play capture");
        player.await("the end of the capture", () -> player.offers("Replay capture"));
        assertEquals(1, shownSession().players().stream().flatMap(p -> p.pieces().stream())
                .filter(piece -> piece.state() == Piece.State.TRACK).count());
        assertEquals("Defender", shownSession().current().name(), "the move is complete");
    }

    private static List<Integer> positions(GameSession session) {
        return session.players().stream().flatMap(p -> p.pieces().stream()).map(Piece::pathIndex).toList();
    }

    private void openTutorial() throws Exception {
        ScreenPlayer.begin(() -> new TutorialWindow(player.frame).setVisible(true));
        player.await("the tutorial", () -> !ScreenPlayer.all(player.front(), JSlider.class).isEmpty());
    }

    private void openCaptureLab() throws Exception {
        ScreenPlayer.get(() -> { player.frame.openCaptureLab(new GameEngine(new BoardRepository())); return null; });
        player.await("the page", () -> player.offers("Play capture"));
    }

    /** What the board looks like at this moment of the film. */
    private int picture(int time) throws Exception {
        return ScreenPlayer.get(() -> {
            timeline().setValue(time);
            var image = new BufferedImage(board().getWidth(), board().getHeight(), BufferedImage.TYPE_INT_RGB);
            var graphics = image.createGraphics();
            board().paint(graphics);
            graphics.dispose();
            return Arrays.hashCode(((DataBufferInt) image.getRaster().getDataBuffer()).getData());
        });
    }

    private GameSession shownSession() throws Exception {
        var field = BoardPanel.class.getDeclaredField("session");
        field.setAccessible(true);
        return ScreenPlayer.get(() -> (GameSession) field.get(board()));
    }

    private BoardPanel board() { return ScreenPlayer.all(player.front(), BoardPanel.class).get(0); }
    private JSlider timeline() { return ScreenPlayer.all(player.front(), JSlider.class).get(0); }

    private JComboBox<?> chapters() {
        return boxes().stream().filter(box -> box.getItemAt(0) instanceof TutorialScript.Text).findFirst().orElseThrow();
    }

    private JComboBox<?> box(Class<?> choices) {
        return boxes().stream().filter(box -> choices.isInstance(box.getItemAt(0))).findFirst().orElseThrow();
    }

    private List<JComboBox<?>> boxes() {
        List<JComboBox<?>> found = new ArrayList<>();
        for (JComboBox<?> box : ScreenPlayer.all(player.front(), JComboBox.class)) found.add(box);
        return found;
    }
}
