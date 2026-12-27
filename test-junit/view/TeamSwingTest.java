package view;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.GraphicsEnvironment;
import java.util.*;
import javax.swing.*;
import model.*;
import org.junit.jupiter.api.*;

public class TeamSwingTest {
  @Test
  public void exportShowsTwoWinnersAndQuotesNames() {
    var p = new Properties();
    p.setProperty("id", "test");
    p.setProperty("started", "2026-01-01T00:00:00Z");
    p.setProperty("captured", "2026-01-01T00:01:00Z");
    p.setProperty("elapsed", "60000");
    p.setProperty("winner", "1");
    for (var c : PlayerColor.values()) {
      p.setProperty("team" + c, D13Game.defaultTeams().get(c).toString());
      p.setProperty("name" + c, c.name());
      p.setProperty("home" + c, "4");
      p.setProperty("ai" + c, "HUMAN");
    }
    p.setProperty("nameRED", "Maya, Noa");
    p.setProperty("nameBLUE", "=1+1");
    String csv = TeamHistory.csv(List.of(p));
    assertEquals(5, csv.lines().count());
    assertEquals(2, csv.lines().filter(line -> line.contains(",Win,")).count());
    assertEquals(2, csv.lines().filter(line -> line.contains(",Loss,")).count());
    assertTrue(csv.contains("\"Maya, Noa\""));
    assertTrue(csv.contains("'=1+1"));
    assertTrue(csv.contains(",RED,PLAYER,"));
    assertFalse(csv.contains("HUMAN"));
    assertTrue(TeamHistory.title(p).contains("Maya, Noa & YELLOW"));
    assertFalse(csv.contains("1st_place"));
  }

  @Test
  public void practiceAndManualSeats() throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          var setup = new D13MatchSetup();
          for (int seat = 0; seat < 4; seat++)
            for (var color : PlayerColor.values()) {
              setup.colorButtons.get(seat).get(color).doClick(0);
              assertEquals(color, setup.colors().get(seat));
              assertEquals(4, new HashSet<>(setup.colors()).size(), "a used color is swapped");
              for (int i = 0; i < 4; i++) {
                assertTrue(setup.colorButtons.get(i).get(setup.colors().get(i)).isSelected());
                assertEquals(i < 2 ? 1 : 2, setup.membership().get(setup.colors().get(i)));
              }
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
    Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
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
              assertTrue(Theme.isDeluxe(), "the 2 vs 2 match has its sunset look");
              for (int width : new int[] {890, 1260, 980}) {
                f.setSize(width, 670);
                f.validate();
                assertTrue(page.board.getWidth() > 300, "board width " + page.board.getWidth());
                assertTrue(page.roll.isShowing());
                assertTrue(page.isShowing());
              }
              f.leaveTeams(page);
              assertFalse(page.isShowing());
              assertFalse(Theme.isDeluxe(), "blue again on the menu");
              assertTrue(f.isShowing());
            } finally {
              m.close();
            }
          } finally {
            f.dispose();
          }
        });
  }

  @Test
  void mixedHistorySortsByCompletionAndKeepsReplayIdentity() throws Exception {
    var result = new Properties();
    result.setProperty("captured", "2026-01-01T12:00:00Z");
    result.setProperty("started", "2025-12-01T00:00:00Z");
    result.setProperty("elapsed", "2000");
    result.setProperty("winner", "1");
    for (var c : PlayerColor.values()) {
      result.setProperty("team" + c, D13Game.defaultTeams().get(c).toString());
      result.setProperty("name" + c, c.name());
      result.setProperty("home" + c, "4");
      result.setProperty("ai" + c, "HUMAN");
    }
    var older = new HistoryRepository.Entry("31/12/2025; 10:00:00", "Easy", 2, "A", "A > B", 12, 1);
    var newer = new HistoryRepository.Entry("03/01/2026; 10:00:00", "Easy", 2, "B", "B > A", 12, 2);
    SwingUtilities.invokeAndWait(
        () -> {
          var page = new HistoryPage(() -> {}, () -> {}, entry -> {});
          page.setEntries(List.of(older, newer), Set.of(1, 2));
          page.setTeamEntries(List.of(result));
          var table = findTable(page);
          assertSame(newer, page.selectedEntry());
          table.setRowSelectionInterval(1, 1);
          assertSame(result, page.selectedTeam());
          assertNull(page.selectedEntry());
          table.setRowSelectionInterval(2, 2);
          assertSame(older, page.selectedEntry());
          assertNull(page.selectedTeam());
        });
  }

  private static JTable findTable(java.awt.Container root) {
    if (root instanceof JTable t) return t;
    for (var child : root.getComponents())
      if (child instanceof java.awt.Container c) {
        var found = findTable(c);
        if (found != null) return found;
      }
    return null;
  }

  @Test
  void teamPageFollowsTheLanguageAndKeepsTypedNames() throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          boolean original = Messages.isHebrew();
          try {
            var setup = new D13MatchSetup();
            setup.fields[0].setText(" Dana ");
            setup.teamFields[0].setText(" Tigers ");
            for (boolean rtl : new boolean[] {true, false}) {
              Messages.apply(rtl);
              Messages.refresh(setup);
              assertEquals(!rtl, setup.getComponentOrientation().isLeftToRight());
              var labels = new ArrayList<String>();
              collectLabels(setup, labels);
              for (var color : PlayerColor.values())
                assertTrue(labels.stream().anyMatch(s -> s.endsWith(" · " + Messages.get(color.label()))));
              assertEquals(
                  rtl ? List.of("Dana", "שחקן 2", "שחקן 3", "שחקן 4") : List.of("Dana", "Player 2", "Player 3", "Player 4"),
                  setup.names());
              assertEquals(List.of("Tigers", ""), setup.teamNames());
            }
          } finally {
            Messages.apply(original);
          }
        });
  }

  @Test
  void aMatchStartsOnlyWithNamesThatCanBeToldApart() throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          var setup = new D13MatchSetup();
          int[] starts = {0};
          setup.onStart = () -> starts[0]++;
          setup.start.doClick(0);
          assertEquals(1, starts[0], "all names may stay empty");
          setup.fields[0].setText("Maya");
          setup.fields[3].setText("maya");
          setup.start.doClick(0);
          setup.fields[3].setText("x".repeat(25));
          setup.start.doClick(0);
          setup.fields[3].setText("Noa");
          setup.teamFields[0].setText("Tigers");
          setup.teamFields[1].setText("TIGERS");
          setup.start.doClick(0);
          setup.teamFields[1].setText("x".repeat(21));
          setup.start.doClick(0);
          assertEquals(1, starts[0]);
          setup.teamFields[1].setText("Lions");
          setup.start.doClick(0);
          assertEquals(2, starts[0]);
        });
  }

  @Test
  void theTeamNamesAreShownInSavedMatches() {
    var p = new Properties();
    p.setProperty("started", "2026-01-01T00:00:00Z");
    p.setProperty("elapsed", "60000");
    p.setProperty("winner", "2");
    for (var c : PlayerColor.values()) {
      p.setProperty("team" + c, D13Game.defaultTeams().get(c).toString());
      p.setProperty("name" + c, c.name());
      p.setProperty("home" + c, "4");
      p.setProperty("ai" + c, "HUMAN");
    }
    assertTrue(TeamHistory.title(p).contains(TeamBoard.team(2, "") + " "), "an older match has no names");
    p.setProperty("title2", "Lions");
    assertTrue(TeamHistory.title(p).contains("Lions "));
    assertTrue(TeamHistory.summary(p).contains("Lions "));
    assertTrue(TeamHistory.summary(p).contains(TeamBoard.team(1, "") + " "));
  }

  private static void collectLabels(java.awt.Container root, List<String> labels) {
    for (var child : root.getComponents()) {
      if (child instanceof JLabel label && label.getText() != null) labels.add(label.getText());
      if (child instanceof java.awt.Container c) collectLabels(c, labels);
    }
  }
}
