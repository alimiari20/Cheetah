package view;

import java.awt.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import javax.swing.*;
import model.*;

final class TeamHistory {
  static <T> void work(GameFrame owner, Callable<T> task, Consumer<T> show) {

    // A modal progress window keeps Swing processing events and prevents a second launch.
    JDialog wait = new JDialog(owner, "Ludo 13", true);
    wait.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
    var bar = new JProgressBar();
    bar.setIndeterminate(true);
    wait.add(bar);
    wait.setSize(320, 72);
    wait.setLocationRelativeTo(owner);
    new SwingWorker<T, Void>() {
      protected T doInBackground() throws Exception {
        return task.call();
      }

      protected void done() {
        wait.dispose();
        try {
          show.accept(get());
        } catch (Exception e) {
          System.getLogger("Ludo13")
              .log(System.Logger.Level.WARNING, "Team match operation failed", e);
          JOptionPane.showMessageDialog(
              owner,
              "Cannot open or save match data. Check the profile and try again.",
              "Ludo 13",
              0);
        }
      }
    }.execute();
    wait.setVisible(true);
  }

  static void open(GameFrame owner, boolean completed) {
    var history = new HistoryRepository();
    work(
        owner,
        () -> history.teamEntries(completed),
        rows -> {
          if (rows.isEmpty()) {
            JOptionPane.showMessageDialog(
                owner,
                completed
                    ? TeamBoard.t("No completed Ludo 13 matches.", "אין משחקים שהסתיימו.")
                    : TeamBoard.t("No saved matches.", "אין משחקים שמורים."));
            return;
          }
          var list = new JList<>(rows.stream().map(TeamHistory::title).toArray(String[]::new));
          list.setFixedCellHeight(38);
          list.setFont(Theme.font(15, Font.BOLD));
          var details = UiKit.area("", 8);
          details.setEditable(false);
          list.addListSelectionListener(
              e -> {
                if (list.getSelectedIndex() >= 0)
                  details.setText(summary(rows.get(list.getSelectedIndex())));
              });
          list.setSelectedIndex(0);
          JPanel panel = new JPanel(new BorderLayout(8, 8));
          panel.add(new JScrollPane(list));
          panel.add(new JScrollPane(details), BorderLayout.SOUTH);
          panel.setPreferredSize(new Dimension(720, 400));
          String[] buttons =
              completed
                  ? new String[] {
                    Messages.get("Replay"), Messages.get("Team CSV"), Messages.get("Regular Ludo")
                  }
                  : new String[] {Messages.get("Resume"), Messages.get("Cancel")};
          int option =
              JOptionPane.showOptionDialog(
                  owner,
                  panel,
                  "LUDO 13",
                  JOptionPane.DEFAULT_OPTION,
                  JOptionPane.PLAIN_MESSAGE,
                  null,
                  buttons,
                  buttons[0]);
          if (list.getSelectedIndex() < 0) return;
          var row = rows.get(list.getSelectedIndex());
          if (option == 0) {
            if (completed)
              work(
                  owner,
                  () -> ReplayRepository.teamReplay(history, row.getProperty("id")),
                  frames -> replay(owner, frames));
            else D13Mode.launch(owner, TeamMatch.restore(row), true);
          }
          if (option == 1 && completed) {
            JFileChooser chooser = new JFileChooser();
            chooser.setSelectedFile(new java.io.File("ludo13.csv"));
            if (chooser.showSaveDialog(owner) != JFileChooser.APPROVE_OPTION) return;
            Path file = chooser.getSelectedFile().toPath();
            work(
                owner,
                () -> Files.writeString(file, csv(rows), StandardOpenOption.CREATE_NEW),
                path -> JOptionPane.showMessageDialog(owner, path.toString()));
          }
        });
  }

  static String title(Properties p) {
    StringJoiner who = new StringJoiner(" & ");
    for (PlayerColor c : PlayerColor.values())
      if (p.getProperty("team" + c).equals(p.getProperty("winner")))
        who.add(p.getProperty("name" + c));
    return Instant.parse(p.getProperty("started"))
            .atZone(ZoneId.systemDefault())
            .toLocalDateTime()
            .withNano(0)
        + "   ·   "
        + Long.parseLong(p.getProperty("elapsed")) / 1000
        + " s   ·   "
        + (p.containsKey("winner")
            ? TeamBoard.t("Team ", "קבוצה ")
                + p.getProperty("winner")
                + TeamBoard.t(" won · ", " ניצחה · ")
                + who
            : TeamBoard.t("Turn ", "תור ")
                + p.getProperty("turn")
                + " · "
                + p.getProperty("name" + p.getProperty("current")));
  }

  static String summary(Properties p) {
    StringBuilder text = new StringBuilder();
    for (int team = 1; team <= 2; team++) {
      int home = 0;
      StringBuilder players = new StringBuilder();
      for (var c : PlayerColor.values())
        if (p.getProperty("team" + c).equals("" + team)) {
          home += Integer.parseInt(p.getProperty("home" + c));
          players.append(
              "\n    "
                  + p.getProperty("name" + c)
                  + " · "
                  + c
                  + " · "
                  + p.getProperty("ai" + c)
                  + TeamBoard.t("    Home ", "    בבית ")
                  + p.getProperty("home" + c)
                  + TeamBoard.t("/4    Moves ", "/4    מהלכים ")
                  + p.getProperty("moves" + c, "0")
                  + TeamBoard.t("    Captures ", "    תפיסות ")
                  + p.getProperty("captures" + c, "0")
                  + TeamBoard.t("    Correct ", "    נכונות ")
                  + p.getProperty("right" + c, "0")
                  + "/"
                  + p.getProperty("asked" + c, "0"));
        }
      text.append(
          TeamBoard.t("Team ", "קבוצה ")
              + team
              + "    "
              + home
              + TeamBoard.t("/8 home", "/8 בבית")
              + players
              + "\n");
    }
    return text.toString();
  }

  static String csv(List<Properties> rows) {
    var out =
        new StringBuilder(
            "\uFEFFmode,id,started,finished,elapsed_ms,team,result,name,color,controller,home,moves,captures,questions,correct\r\n");
    for (var p : rows)
      for (var c : PlayerColor.values()) {
        String team = p.getProperty("team" + c), name = p.getProperty("name" + c);
        if (name.stripLeading().matches("^[=+@-].*")) name = "'" + name;
        out.append(
                String.join(
                    ",",
                    "LUDO13",
                    p.getProperty("id"),
                    p.getProperty("started"),
                    p.getProperty("captured"),
                    p.getProperty("elapsed"),
                    team,
                    team.equals(p.getProperty("winner")) ? "Win" : "Loss",
                    "\"" + name.replace("\"", "\"\"") + "\"",
                    c.name(),
                    p.getProperty("ai" + c),
                    p.getProperty("home" + c),
                    p.getProperty("moves" + c, "0"),
                    p.getProperty("captures" + c, "0"),
                    p.getProperty("asked" + c, "0"),
                    p.getProperty("right" + c, "0")))
            .append("\r\n");
      }
    return out.toString();
  }

  static void replay(GameFrame owner, List<Properties> frames) {
    var board = new BoardPanel();
    var slider = new JSlider(0, frames.size() - 1, 0);
    var label = UiKit.area("", 4);
    label.setEditable(false);
    Runnable draw =
        () -> {
          var p = frames.get(slider.getValue());
          var g = TeamMatch.restore(p).game;
          board.setSession(g.session());
          label.setText(
              TeamBoard.t("Turn ", "תור ")
                  + g.session().turn()
                  + "  ·  "
                  + p.getProperty("event")
                  + (g.finished()
                      ? "\n" + title(p)
                      : g.resolving()
                          ? "\n"
                              + p.getProperty(
                                  Messages.isHebrew() ? "he" : "prompt", p.getProperty("prompt"))
                          : ""));
        };
    slider.addChangeListener(e -> draw.run());
    draw.run();
    var timer =
        new javax.swing.Timer(
            650,
            e -> {
              if (slider.getValue() < slider.getMaximum()) slider.setValue(slider.getValue() + 1);
              else ((javax.swing.Timer) e.getSource()).stop();
            });
    var row = new JPanel(new BorderLayout());
    var toggle = Theme.button("Play / Pause", false);
    toggle.addActionListener(
        e -> {
          if (timer.isRunning()) timer.stop();
          else timer.start();
        });
    row.add(toggle, BorderLayout.WEST);
    row.add(slider);
    var panel = new JPanel(new BorderLayout());
    panel.add(new JScrollPane(label), BorderLayout.NORTH);
    panel.add(board);
    panel.add(row, BorderLayout.SOUTH);
    panel.setPreferredSize(
        new Dimension(
            Math.min(780, owner.getWidth() - 100), Math.min(720, owner.getHeight() - 130)));
    timer.start();
    try {
      JOptionPane.showMessageDialog(owner, panel, "LUDO 13 · Replay", JOptionPane.PLAIN_MESSAGE);
    } finally {
      timer.stop();
    }
  }
}
