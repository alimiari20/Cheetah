package view;

import java.awt.*;
import java.util.List;
import javax.swing.*;
import model.*;

/** The screen of the 2 vs 2 match, a wooden board in the savanna at sunset (see SunsetScene). */
final class TeamBoard extends UiKit.GradientPage {
  final BoardPanel board = new BoardPanel();
  final JLabel turn = Theme.label("", 22, Font.BOLD, Theme.Tone.ACCENT),
      guide = Theme.label("", 15, Font.BOLD, Theme.Tone.TEXT);
  final JButton roll = Theme.button("Roll [R]", true);
  final JPanel primary = UiKit.transparent(new CardLayout());
  final JLabel last = Theme.label("", 14, Font.BOLD, Theme.Tone.TEXT);
  private final JLabel[] players = new JLabel[4];

  void roster(TeamMatch match) {
    int index = 0;
    for (int team = 1; team <= 2; team++)
      for (var player : match.game.session().players()) {
        var c = player.color();
        if (match.game.teamOf(c) != team) continue;
        var label = players[index++];
        boolean current = player == match.game.session().current();
        String name = player.name();
        label.setText(
            (current ? "▶ " : "")
                + PlayerSymbols.letter(c)
                + " "
                + (name.length() > 13 ? name.substring(0, 12) + "…" : name)
                + " · "
                + player.finishedCount()
                + "/4"
                + (match.controls.get(c).automated() ? " " + t("Robot", "רובוט") : ""));
        label.setToolTipText(
            name
                + " · "
                + Messages.get(c.label())
                + " · "
                + Messages.get(match.controls.get(c).toString()));
        Theme.foreground(label, current ? Theme.Tone.ACCENT : Theme.Tone.TEXT);
      }
  }

  boolean paused;

  static String t(String en, String he) {
    return Messages.isHebrew() ? he : en;
  }

  /** The name of a team, or "Team 1" when the players gave it none. */
  static String team(int number, String name) {
    return name.isEmpty() ? t("Team ", "קבוצה ") + number : name;
  }

  TeamBoard() {
    super(new BorderLayout(10, 8), true);
    setBorder(BorderFactory.createEmptyBorder(8, 14, 12, 14));
    board.lieInScenery();
  }

  @Override
  protected void paintComponent(Graphics graphics) {
    Graphics2D g = MenuStyle.smooth(graphics);
    SunsetScene.paintMatch(g, this, board);
    g.dispose();
  }

  void installTactical(D13Mode mode, JComponent die, JComponent controls) {
    JPanel bar = UiKit.transparent(new BorderLayout(8, 0));
    // Equal-width buttons, wide enough for the longest label in the current language.
    JPanel actions =
        new JPanel(new GridLayout(1, 4, 5, 0)) {
          @Override
          public Dimension getPreferredSize() {
            int widest = 0;
            for (var c : getComponents())
              if (c instanceof AbstractButton b) {
                var insets = b.getInsets();
                widest =
                    Math.max(
                        widest,
                        b.getFontMetrics(b.getFont()).stringWidth(b.getText())
                            + insets.left
                            + insets.right
                            + 6);
              }
            return new Dimension(Math.max(482, 4 * widest + 15), 42);
          }
        };
    actions.setOpaque(false);
    button(actions, "Learn", mode::rules);
    button(actions, "Settings", mode::settings);
    button(actions, "Pause [Esc]", mode::pause);
    button(actions, "Save & exit", mode::leave);
    bar.add(Theme.label("LUDO X JACKAROO", 20, Font.BOLD, Theme.Tone.ACCENT), BorderLayout.LINE_START);
    bar.add(last);
    bar.add(actions, BorderLayout.LINE_END);
    add(bar, BorderLayout.NORTH);
    JPanel center = UiKit.transparent(new BorderLayout(0, 4));
    center.add(board);
    JPanel scores = UiKit.transparent(new GridLayout(1, 2, 8, 0));
    for (int team = 0; team < 2; team++) {
      var card = new UiKit.GlassCard(new GridLayout(0, 1, 0, 3));
      card.setBorder(BorderFactory.createEmptyBorder(6, 10, 7, 10));
      card.add(mode.teamLabel(team));
      for (int j = 0; j < 2; j++) {
        int i = 2 * team + j;
        players[i] = Theme.label("", 15, Font.BOLD, Theme.Tone.TEXT);
        card.add(players[i]);
      }
      card.add(mode.progress(team));
      scores.add(card);
    }
    center.add(scores, BorderLayout.SOUTH);
    add(center);
    JPanel right = new UiKit.GlassCard(new BorderLayout(0, 7));
    right.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
    JPanel top = UiKit.transparent(new BorderLayout(5, 6));
    JPanel title = UiKit.transparent(new GridLayout(2, 1));
    title.add(turn);
    title.add(mode.teammateLabel());
    top.add(title, BorderLayout.NORTH);
    die.setPreferredSize(new Dimension(91, 100));
    top.add(die, BorderLayout.WEST);
    top.add(mode.diceMeaning());
    right.add(top, BorderLayout.NORTH);
    right.add(controls);
    primary.add(roll, "roll");
    primary.add(mode.confirmButton(), "choose");
    primary.setPreferredSize(new Dimension(260, 48));
    JPanel column = UiKit.transparent(new BorderLayout(0, 6));
    column.add(FitWidthPanel.scroll(right));
    column.add(primary, BorderLayout.SOUTH);
    column.setPreferredSize(new Dimension(350, 480));
    add(column, BorderLayout.EAST);
    add(guide, BorderLayout.SOUTH);
    roll.addActionListener(e -> mode.roll());
    board.setOnSelect(mode::select);
    board.setOnPreview(mode::hover);
    board.setMovePreview(mode::landings);
  }

  static void button(JPanel p, String label, Runnable run) {
    var b = Theme.button(label, false);
    b.addActionListener(e -> run.run());
    p.add(b);
  }

  void renderTactical(String team, GameSession s, String text, boolean enabled) {
    board.setSession(s);
    if (FamilySettings.reduced) board.cancelHop();
    Messages.bind(
        turn,
        () -> turn.setText(PlayerSymbols.letter(s.current().color()) + " " + s.current().name()));
    String info =
        t("Turn ", "תור ")
            + s.turn()
            + " · "
            + team
            + " · "
            + Messages.get(s.current().color().label());
    turn.setToolTipText(s.current().name() + " · " + info);
    guide.setText(info + "    |    " + Messages.get(text));
    guide.setToolTipText(Messages.get(text));
    roll.setEnabled(enabled);
  }

  void familyPrimary(boolean selecting) {
    ((CardLayout) primary.getLayout()).show(primary, selecting ? "choose" : "roll");
  }

  void tacticalPreview(List<String> squares) {
    board.setTacticalHighlights(squares);
  }

  boolean isPaused() {
    return paused;
  }
}
