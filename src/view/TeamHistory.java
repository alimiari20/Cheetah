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

    work(owner, task, show, () -> {});
  }

  static <T> void work(GameFrame owner, Callable<T> task, Consumer<T> show, Runnable failed) {
    // The screen stays as it is for this short moment: it still paints, but takes no clicks and no keys,
    // so nothing starts twice.
    SecondaryLoop wait = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
    KeyEventDispatcher keys = event -> true;
    JComponent cover = new JComponent() {};
    cover.addMouseListener(new java.awt.event.MouseAdapter() {});
    cover.setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
    JLayeredPane pane = owner.getLayeredPane();
    cover.setBounds(0, 0, pane.getWidth(), pane.getHeight());
    pane.add(cover, Integer.valueOf(JLayeredPane.DRAG_LAYER));
    KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(keys);
    new SwingWorker<T, Void>() {
      protected T doInBackground() throws Exception {
        return task.call();
      }

      protected void done() {
        KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(keys);
        pane.remove(cover);
        pane.repaint();
        wait.exit();
        try {
          show.accept(get());
        } catch (Exception e) {
          failed.run();
          System.getLogger("Ludo13")
              .log(System.Logger.Level.WARNING, "Team match operation failed", e);
          Dialogs.showMessageDialog(
              owner,
              "Cannot open or save match data. Check the profile and try again.",
              DeluxePage.NAME,
              JOptionPane.ERROR_MESSAGE);
        }
      }
    }.execute();
    wait.enter();
  }

  static void play(GameFrame owner, Properties row) {
    work(
        owner,
        () -> ReplayRepository.teamReplay(new HistoryRepository(), row.getProperty("id")),
        frames -> replay(owner, frames));
  }

  static void export(GameFrame owner, List<Properties> rows) {
    JFileChooser chooser = Dialogs.fileChooser(); // the shared chooser with translated labels
    chooser.setSelectedFile(new java.io.File("ludo13.csv"));
    if (chooser.showSaveDialog(owner) != JFileChooser.APPROVE_OPTION) return;
    Path file = chooser.getSelectedFile().toPath();
    if (Files.exists(file)) {
      Dialogs.showMessageDialog(owner, "Save to a new file. Existing files are preserved.");
      return;
    }
    work(
        owner,
        () -> Files.writeString(file, csv(rows), StandardOpenOption.CREATE_NEW),
        path -> Dialogs.showMessageDialog(owner, path.toString()));
  }

  /** The page of the saved matches; false when the player goes back without opening one. */
  static boolean resume(GameFrame owner) {
    boolean[] opened = {false};
    work(
        owner,
        () -> new HistoryRepository().teamEntries(false),
        rows -> {
          if (rows.isEmpty()) {
            Dialogs.showMessageDialog(
                owner, TeamBoard.t("No saved matches.", "אין משחקים שמורים."), DeluxePage.NAME, JOptionPane.PLAIN_MESSAGE);
            return;
          }
          Properties saved = chooseSaved(owner, rows);
          if (saved == null) return;
          opened[0] = true;
          D13Mode.launch(owner, TeamMatch.restore(saved), true);
        });
    return opened[0];
  }

  private static Properties chooseSaved(GameFrame owner, List<Properties> rows) {
    var list = new JList<>(rows.stream().map(TeamHistory::title).toArray(String[]::new));
    list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    list.setFixedCellHeight(42);
    list.setFont(Theme.font(15, Font.BOLD));
    Theme.background(list, Theme.Tone.BACKGROUND);
    Theme.listSelection(list);
    list.setCellRenderer(
        new DefaultListCellRenderer() {
          @Override
          public Component getListCellRendererComponent(
              JList<?> rowsList, Object value, int index, boolean selected, boolean focus) {
            super.getListCellRendererComponent(rowsList, value, index, selected, focus);
            setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 14));
            return this;
          }
        });
    Messages.bind(list, () -> list.getAccessibleContext().setAccessibleName(Messages.get("Continue a saved match")));
    var details = UiKit.area("", 8);
    details.setEditable(false);
    details.setFont(Theme.font(14, Font.PLAIN));
    list.addListSelectionListener(
        e -> {
          if (list.getSelectedIndex() >= 0) details.setText(summary(rows.get(list.getSelectedIndex())));
        });
    list.setSelectedIndex(0);
    JPanel card = new UiKit.GlassCard(new BorderLayout(0, 12), 34);
    card.setBorder(BorderFactory.createEmptyBorder(18, 22, 20, 22));
    JLabel heading = Theme.label("Continue a saved match", 22, Font.BOLD, Theme.Tone.ACCENT);
    heading.setHorizontalAlignment(SwingConstants.CENTER);
    card.add(heading, BorderLayout.NORTH);
    JPanel middle = UiKit.transparent(new GridLayout(2, 1, 0, 10));
    for (JComponent part : new JComponent[] {list, details}) {
      var scroll = new JScrollPane(part);
      Theme.lineBorder(scroll, null);
      middle.add(scroll);
    }
    card.add(middle, BorderLayout.CENTER);
    JPanel body = UiKit.transparent(new BorderLayout());
    body.setBorder(BorderFactory.createEmptyBorder(12, 24, 18, 24));
    body.add(card);
    Properties[] chosen = {null};
    DeluxePage.show(
        owner,
        DeluxePage.NAME,
        body,
        900,
        580,
        page -> {
          var open =
              new DeluxeButton(
                  "Resume",
                  null,
                  true,
                  18,
                  () -> {
                    chosen[0] = rows.get(list.getSelectedIndex());
                    page.dispose();
                  });
          JPanel holder = UiKit.transparent(new FlowLayout(FlowLayout.CENTER, 0, 0));
          holder.add(open);
          card.add(holder, BorderLayout.SOUTH);
          page.getRootPane().setDefaultButton(open);
        });
    return chosen[0];
  }

  static String winners(Properties p) {
    StringJoiner names = new StringJoiner(" & ");
    for (PlayerColor c : PlayerColor.values())
      if (p.getProperty("team" + c).equals(p.getProperty("winner")))
        names.add(p.getProperty("name" + c));
    return names.toString();
  }

  static String title(Properties p) {
    String who = winners(p);
    return Instant.parse(p.getProperty("started"))
            .atZone(ZoneId.systemDefault())
            .toLocalDateTime()
            .withNano(0)
        + "   ·   "
        + Long.parseLong(p.getProperty("elapsed")) / 1000
        + " s   ·   "
        + (p.containsKey("winner")
            ? TeamBoard.team(
                    Integer.parseInt(p.getProperty("winner")),
                    TeamMatch.teamName(p, Integer.parseInt(p.getProperty("winner"))))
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
                  + Messages.get(c.label())
                  + " · "
                  + Messages.get(AiLevel.valueOf(p.getProperty("ai" + c)).toString())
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
          TeamBoard.team(team, TeamMatch.teamName(p, team))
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
                    AiLevel.HUMAN.name().equals(p.getProperty("ai" + c)) ? "PLAYER" : p.getProperty("ai" + c),
                    p.getProperty("home" + c),
                    p.getProperty("moves" + c, "0"),
                    p.getProperty("captures" + c, "0"),
                    p.getProperty("asked" + c, "0"),
                    p.getProperty("right" + c, "0")))
            .append("\r\n");
      }
    return out.toString();
  }

  static String describe(List<Properties> frames, int index, D13Game game) {
    Properties p = frames.get(index), prev = frames.get(Math.max(0, index - 1));
    String actor = prev.getProperty("name" + prev.getProperty("current"), "") + " · ";
    if (index == 0) return TeamBoard.t("Start", "התחלה");
    if (p.stringPropertyNames().stream().anyMatch(k -> k.startsWith("replacement.")))
      return TeamBoard.t("Seat controls changed", "השליטה בשחקנים השתנתה");
    String captures = p.getProperty("action.captures", p.getProperty("answer.captures", ""));
    String suffix =
        captures.isEmpty()
            ? ""
            : TeamBoard.t(" · Captured ", " · נתפסו ")
                + Arrays.stream(captures.split(","))
                    .map(id -> BeginnerGuide.hero(game, id))
                    .collect(java.util.stream.Collectors.joining(", "));
    if (p.containsKey("answer.id")) {
      String selected = p.getProperty("answer.selected");
      return actor
          + (selected.equals(p.getProperty("answer.correct"))
              ? TeamBoard.t("Correct answer", "תשובה נכונה")
              : TeamBoard.t("Wrong answer", "תשובה שגויה"))
          + " · "
          + prev.getProperty(
              (Messages.isHebrew() ? "he" : "choice") + selected,
              prev.getProperty("choice" + selected, selected))
          + " · "
          + BeginnerGuide.hero(game, p.getProperty("answer.piece"))
          + " ("
          + p.getProperty("answer.distance")
          + ")"
          + suffix;
    }
    if (p.containsKey("action.skip"))
      return actor
          + TeamBoard.t("Skip ", "דילוג על ")
          + p.getProperty("name" + p.getProperty("action.skip"));
    if (p.containsKey("action.leg.0")) {
      var moves = new StringJoiner(" · ");
      for (int i = 0; p.containsKey("action.leg." + i); i++) {
        var leg = p.getProperty("action.leg." + i).split(",");
        moves.add(
            BeginnerGuide.hero(game, leg[0])
                + " "
                + (leg[1].equals("-1") ? Messages.get("Base") : leg[1])
                + " → "
                + leg[2]);
      }
      return actor + moves + suffix;
    }
    if (p.getProperty("event", "").endsWith(" · Pass")) return actor + TeamBoard.t("Pass", "מעבר");
    if (p.getProperty("event", "").endsWith(" · Third six canceled"))
      return actor + TeamBoard.t("Third six canceled", "השש השלישי בוטל");
    if (!p.getProperty("face", "").isBlank())
      return actor + FamilySettings.title(D13Game.Face.valueOf(p.getProperty("face")));
    return p.getProperty("event", "");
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
                  + describe(frames, slider.getValue(), g)
                  + (g.finished()
                      ? "\n" + title(p)
                      : g.resolving()
                          ? "\n"
                              + (Messages.isHebrew() && !p.containsKey("he")
                                  ? Messages.get(QuestionDialog.NO_TRANSLATION) + "\n"
                                  : "")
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
    var row = new JPanel(new BorderLayout(5, 4));
    var nav = UiKit.transparent(new GridLayout(1, 4, 6, 0));
    var previous = Theme.button("PREVIOUS EVENT", false);
    var toggle = Theme.button("Play / Pause", false);
    var next = Theme.button("NEXT EVENT", false);
    var speed = new JComboBox<>(new String[] {"0.5×", "1×", "2×", "4×"});
    speed.setSelectedIndex(1);
    speed.getAccessibleContext().setAccessibleName(Messages.get("Playback speed"));
    speed.addActionListener(
        e -> {
          int delay = new int[] {1300, 650, 325, 163}[speed.getSelectedIndex()];
          timer.setDelay(delay);
          timer.setInitialDelay(delay);
        });
    previous.addActionListener(
        e -> {
          timer.stop();
          slider.setValue(slider.getValue() - 1);
        });
    next.addActionListener(
        e -> {
          timer.stop();
          slider.setValue(slider.getValue() + 1);
        });
    toggle.addActionListener(
        e -> {
          if (timer.isRunning()) timer.stop();
          else {
            if (slider.getValue() == slider.getMaximum()) slider.setValue(0);
            timer.start();
          }
        });
    slider.addChangeListener(
        e -> {
          if (slider.getValueIsAdjusting()) timer.stop();
        });
    for (var c : new JComponent[] {previous, toggle, next, speed}) nav.add(c);
    row.add(nav);
    row.add(slider, BorderLayout.NORTH);
    var panel = new JPanel(new BorderLayout());
    panel.add(new JScrollPane(label), BorderLayout.NORTH);
    panel.add(board);
    panel.add(row, BorderLayout.SOUTH);
    panel.setPreferredSize(
        new Dimension(
            Math.min(780, owner.getWidth() - 100), Math.min(720, owner.getHeight() - 130)));
    panel.applyComponentOrientation(Messages.orientation());
    board.setComponentOrientation(ComponentOrientation.LEFT_TO_RIGHT);
    timer.start();
    try {
      Dialogs.showPage(owner, panel, "Replay");
    } finally {
      timer.stop();
    }
  }
}
