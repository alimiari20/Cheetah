package view;

import java.awt.*;
import java.util.List;
import javax.swing.*;
import model.*;

final class TeamBoard extends UiKit.GradientPage {
  final BoardPanel board = new BoardPanel();
  final JLabel turn = Theme.label("", 19, Font.BOLD, Theme.Tone.ACCENT),
      guide = Theme.label("", 15, Font.BOLD, Theme.Tone.TEXT);
  final JButton roll = Theme.button("Roll [R]", true);
  final JPanel primary = UiKit.transparent(new CardLayout());
  final JTextArea roster = UiKit.area("", 4);
  boolean paused;

  static String t(String en, String he) {
    return Messages.isHebrew() ? he : en;
  }

  TeamBoard() {
    super(new BorderLayout(10, 8));
    setBorder(BorderFactory.createEmptyBorder(8, 14, 12, 14));
  }

  void installTactical(D13Mode mode, JComponent die, JComponent controls) {
    JPanel bar = UiKit.transparent(new GridLayout(1, 6, 6, 0));
    bar.add(UiKit.goldLabel("LUDO 13   /   2 × 2"));
    button(bar, "Learn", mode::rules);
    button(bar, "Settings", mode::settings);
    button(bar, "Pause [Esc]", mode::pause);
    button(bar, "Restart", mode::rematch);
    button(bar, "Save & exit", mode::leave);
    add(bar, BorderLayout.NORTH);
    JPanel center = UiKit.transparent(new BorderLayout(0, 5));
    center.add(board);
    JPanel scores = UiKit.transparent(new GridLayout(1, 2, 8, 0));
    roster.setColumns(0);
    roster.setBorder(BorderFactory.createEmptyBorder(3, 8, 3, 8));
    roster.setEditable(false);
    roster.setLineWrap(false);
    roster.setFont(Theme.font(15, Font.BOLD));
    roster.setOpaque(false);
    var seats = new JScrollPane(roster);
    seats.setBorder(null);
    seats.getViewport().setOpaque(false);
    seats.setOpaque(false);
    scores.add(seats);
    scores.add(mode.teamSummary());
    center.add(scores, BorderLayout.SOUTH);
    add(center);
    JPanel right = new UiKit.GlassCard(new BorderLayout(0, 7));
    right.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
    JPanel top = UiKit.transparent(new BorderLayout(5, 6));
    JPanel title = UiKit.transparent(new GridLayout(2, 1));
    title.add(turn);
    title.add(mode.teammateLabel());
    top.add(title, BorderLayout.NORTH);
    die.setPreferredSize(new Dimension(88, 95));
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
    column.setPreferredSize(new Dimension(370, 480));
    add(column, BorderLayout.EAST);
    add(guide, BorderLayout.SOUTH);
    roll.addActionListener(e -> mode.roll());
    board.setOnSelect(mode::select);
    board.setOnPreview(mode::hover);
  }

  static void button(JPanel p, String label, Runnable run) {
    var b = Theme.button(label, false);
    b.addActionListener(e -> run.run());
    p.add(b);
  }

  void renderTactical(GameSession s, String text, boolean enabled) {
    board.setSession(s);
    if (FamilySettings.reduced) board.cancelHop();
    Messages.bind(
        turn,
        () ->
            turn.setText(
                s.turn()
                    + "   ·   "
                    + s.current().name()
                    + "   ·   "
                    + Messages.get(s.current().color().label())));
    Messages.set(guide, text);
    guide.setToolTipText(text);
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
