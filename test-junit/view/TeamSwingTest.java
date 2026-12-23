package view;

import static org.junit.Assert.*;

import java.awt.GraphicsEnvironment;
import java.util.*;
import javax.swing.*;
import model.*;
import org.junit.*;

public class TeamSwingTest {
  @Test
  public void practiceAndManualSeats() throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          var setup = new D13MatchSetup();
          for (int i = 1; i < 4; i++) {
            setup.partnerBoxes.get(0).setSelectedItem(i);
            setup.colorBoxes.get(i).setSelectedItem(PlayerColor.RED);
            assertEquals(4, new HashSet<>(setup.colors()).size());
            assertEquals(
                setup.membership().get(setup.colors().get(0)),
                setup.membership().get(setup.colors().get(i)));
          }
          var p = new FirstPlayPractice(() -> {});
          for (int i = 0; i < 3; i++) {
            p.primary.doClick(0);
            p.choices.setSelectedIndex(0);
            p.primary.doClick(0);
          }
          assertTrue(p.complete());
        });
  }

  @Test
  public void boardReturnsToMenuAfterResize() throws Exception {
    Assume.assumeFalse(GraphicsEnvironment.isHeadless());
    SwingUtilities.invokeAndWait(
        () -> {
          var f = new GameFrame();
          try {
            f.showMainMenu();
            f.setVisible(true);
            var setup = new D13MatchSetup();
            var m =
                new D13Mode(
                    f,
                    new TeamMatch(
                        setup.names(), setup.colors(), setup.membership(), setup.controls()),
                    new QuestionBank(new Random()));
            try {
              var page = m.page();
              f.openTeams(m, page);
              for (int width : new int[] {890, 1260, 980}) {
                f.setSize(width, 670);
                f.validate();
                assertTrue("board width " + page.board.getWidth(), page.board.getWidth() > 300);
                assertTrue(page.roll.isShowing());
                assertTrue(page.isShowing());
              }
              f.leaveTeams(page);
              assertFalse(page.isShowing());
              assertTrue(f.isShowing());
            } finally {
              m.close();
            }
          } finally {
            f.dispose();
          }
        });
  }
}
