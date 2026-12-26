package view;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import model.D13Game;
import model.Piece;
import model.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The leaning wooden board of the 2 vs 2 match: every square and every hero is where the picture shows it. */
class SunsetBoardTest {
  @ParameterizedTest
  @CsvSource({"1111,592", "605,452", "520,400", "1530,830", "400,900", "2200,1300"})
  void theWholeBoardFitsIntoItsPanel(int width, int height) {
    SunsetBoard board = SunsetBoard.fit(width, height);
    Rectangle panel = new Rectangle(0, 0, width, height);
    for (int[] corner : new int[][] {{0, 0}, {15, 0}, {15, 15}, {0, 15}})
      assertTrue(panel.contains(board.at(corner[0], corner[1])), "corner " + corner[0] + "," + corner[1]);
    assertTrue(board.cheetah() == 0 || board.cheetahLeft() >= 0, "the cheetah is not cut off");
    assertTrue(board.cheetah() == 0 || board.cheetahMiddle() < board.at(0, 7).getX());
  }

  @Test
  void theSquaresFollowEachOtherAndTheNearOnesAreLarger() {
    SunsetBoard board = SunsetBoard.fit(1111, 592);
    for (int i = 0; i < 15; i++) {
      assertTrue(board.unit(i + 1) > board.unit(i));
      assertTrue(board.at(3, i + 1).getY() - board.at(3, i).getY() > 30, "row " + i);
      assertEquals(board.unit(i), board.at(8, i).getX() - board.at(7, i).getX(), .001);
    }
    // measured on the picture of the board
    Point2D first = board.at(0, 0), last = board.at(15, 15);
    assertEquals(board.picture(342.82, 118.03).getX(), first.getX(), .1);
    assertEquals(board.picture(342.82, 118.03).getY(), first.getY(), .1);
    assertEquals(board.picture(933.39, 658.07).getX(), last.getX(), .1);
    assertEquals(board.picture(933.39, 658.07).getY(), last.getY(), .1);
  }

  @ParameterizedTest
  @CsvSource({"1111,592", "605,452", "1530,830"})
  void aClickOnAHeroSelectsThisHero(int width, int height) throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          var session = D13Game.practice(new java.util.Random(1)).session();
          var panel = new BoardPanel();
          List<String> selected = new ArrayList<>();
          panel.lieInScenery();
          panel.setReducedMotion(true);
          panel.setSize(width, height);
          panel.setSession(session);
          panel.setOnSelect(selected::add);
          var graphics = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB).createGraphics();
          SunsetBoard place = SunsetBoard.fit(width, height);
          for (Player player : session.players())
            for (Piece piece : player.pieces()) {
              panel.setOpponentSelectionIds(Set.of(piece.id()));
              panel.paint(graphics);
              double[] yard = BoardPanel.castleArea(session.board(), piece.color(), 0, 0, 1);
              Point2D at =
                  place.at(
                      yard[0] + 3 + (BoardPanel.leftInCastle(piece.number()) ? -1.25 : 1.25),
                      yard[1] + 3 + (piece.number() < 2 ? -1.25 : 1.25));
              panel.dispatchEvent(
                  new MouseEvent(panel, MouseEvent.MOUSE_CLICKED, 0, 0, (int) at.getX(), (int) at.getY(), 1, false));
              assertEquals(piece.id(), selected.isEmpty() ? null : selected.get(selected.size() - 1));
            }
          graphics.dispose();
        });
  }

  @Test
  void everyPictureOfTheSceneryIsInTheGame() throws Exception {
    for (String name : new String[] {"savanna", "cheetah", "watcher"})
      for (String time : new String[] {"day", "night"}) check("sunset-" + name + "-" + time + ".png");
    BufferedImage edge = check("sunset-board-edge.png");
    for (String time : new String[] {"day", "night"}) {
      BufferedImage board = check("sunset-board-" + time + ".jpg");
      assertEquals(edge.getWidth(), board.getWidth());
      assertEquals(edge.getHeight(), board.getHeight());
    }
  }

  private static BufferedImage check(String file) throws Exception {
    try (var in = SunsetScene.class.getResourceAsStream(file)) {
      assertNotNull(in, file);
      return ImageIO.read(in);
    }
  }
}
