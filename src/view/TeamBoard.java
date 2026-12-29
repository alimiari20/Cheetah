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
  private final Chip[] players = new Chip[4];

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
        label.show(index - 1, c, current);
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
    JButton pause = Theme.button("Pause [Esc]", false);       // the lesson, the settings and the way out are inside
    pause.addActionListener(e -> mode.pause());
    JPanel actions =
        new JPanel(new BorderLayout()) {
          @Override
          public Dimension getPreferredSize() {
            return new Dimension(Math.max(150, super.getPreferredSize().width + 12), 42);
          }
        };
    actions.setOpaque(false);
    actions.add(pause);
    bar.add(Theme.label("LUDO X JACKAROO", 20, Font.BOLD, Theme.Tone.ACCENT), BorderLayout.LINE_START);
    bar.add(last);
    JPanel corner = UiKit.transparent(new BorderLayout(8, 0));
    JPanel hint = UiKit.transparent(new GridBagLayout());
    hint.add(new RulesHint(false, mode::showMap));
    corner.add(hint, BorderLayout.LINE_START);
    corner.add(actions, BorderLayout.CENTER);
    bar.add(corner, BorderLayout.LINE_END);
    add(bar, BorderLayout.NORTH);
    JPanel center = UiKit.transparent(new BorderLayout(0, 4));
    center.add(board);
    JPanel scores = UiKit.transparent(new GridLayout(1, 2, 8, 0));
    for (int team = 0; team < 2; team++) {
      var card = new UiKit.GlassCard(new BorderLayout(0, 5));
      card.setBorder(BorderFactory.createEmptyBorder(6, 10, 7, 10));
      card.add(mode.teamLabel(team), BorderLayout.NORTH);
      JPanel pair = new Pair();
      card.add(pair);
      for (int j = 0; j < 2; j++) {
        int i = 2 * team + j;
        players[i] = new Chip();
        pair.add(players[i]);
      }
      card.add(mode.progress(team), BorderLayout.SOUTH);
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
    this.die = die;
    this.top = top;
    this.meaning = mode.diceMeaning();
    this.right = right;
    this.controls = controls;
    moves(false);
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

  private JComponent die, top, meaning, right, controls;
  private final JPanel stage = UiKit.transparent(new GridBagLayout());      // keeps the big die in the middle
  private Boolean listed;

  /** Before the roll there is a big die above the roll button; after it a small die and the list of moves. */
  void moves(boolean shown) {
    if (right == null || listed != null && listed == shown) return;
    listed = shown;
    top.remove(die);
    top.remove(stage);
    top.remove(meaning);
    right.remove(top);
    right.remove(controls);
    die.setPreferredSize(shown ? new Dimension(91, 100) : new Dimension(180, 180));
    if (shown) top.add(die, BorderLayout.WEST);
    else {
      stage.add(die);
      top.add(stage, BorderLayout.CENTER);
    }
    top.add(meaning, shown ? BorderLayout.CENTER : BorderLayout.SOUTH);
    right.add(top, shown ? BorderLayout.NORTH : BorderLayout.CENTER);
    right.add(controls, shown ? BorderLayout.CENTER : BorderLayout.SOUTH);
    controls.setVisible(shown);
    right.revalidate();
    right.repaint();
  }

  /** Two players beside each other, or below each other when large text does not fit beside. */
  private static final class Pair extends JPanel {
    private static final int GAP = 8;

    Pair() {
      super(null);
      setOpaque(false);
    }

    private boolean beside() {
      if (getWidth() == 0) return true;
      for (Component player : getComponents())
        if (2 * player.getPreferredSize().width + GAP > getWidth()) return false;
      return true;
    }

    @Override
    public Dimension getPreferredSize() {
      int wide = 0, high = 0;
      for (Component player : getComponents()) {
        wide = Math.max(wide, player.getPreferredSize().width);
        high = Math.max(high, player.getPreferredSize().height);
      }
      return beside() ? new Dimension(2 * wide + GAP, high) : new Dimension(wide, 2 * high + 3);
    }

    @Override
    public void doLayout() {
      boolean beside = beside(), first = getComponentOrientation().isLeftToRight();
      int wide = beside ? (getWidth() - GAP) / 2 : getWidth(), high = beside ? getHeight() : (getHeight() - 3) / 2;
      for (int i = 0; i < getComponentCount(); i++) {
        int column = first ? i : 1 - i;
        getComponent(i).setBounds(beside ? column * (wide + GAP) : 0, beside ? 0 : i * (high + 3), wide, high);
      }
      if (getHeight() != getPreferredSize().height) SwingUtilities.invokeLater(this::revalidate);
    }
  }

  /** One player on a plate in the color of the heroes; the plate of the player whose turn it is is bright and has a frame. */
  static final class Chip extends JLabel {
    private PlayerColor color;
    private boolean current;

    Chip() {
      setFont(Theme.font(15, Font.BOLD));
      setBorder(BorderFactory.createEmptyBorder(4, 9, 4, 9));
      setIconTextGap(6);
    }

    void show(int hero, PlayerColor color, boolean current) {
      if (this.color == color && this.current == current) return;
      this.color = color;
      this.current = current;
      setIcon(new Hero(hero, color));
      repaint();
    }

    Color plate() {
      Color team = color == null ? Theme.Tone.SURFACE.color() : Theme.player(color);
      Color plate = current ? team : Theme.blend(team, Theme.Tone.BACKGROUND.color(), Theme.isDarkMode() ? .7f : .62f);
      while (Math.max(contrast(plate, Theme.INK), contrast(plate, Color.WHITE)) < 4.6) plate = Theme.blend(plate, Color.BLACK, .04f);
      return plate;
    }

    /** Dark or light letters, whichever are easier to read on the plate; so every color profile works. */
    @Override
    public Color getForeground() {
      Color plate = plate();
      return contrast(plate, Theme.INK) >= contrast(plate, Color.WHITE) ? Theme.INK : Color.WHITE;
    }

    static double contrast(Color one, Color two) {
      double a = light(one) + .05, b = light(two) + .05;
      return Math.max(a, b) / Math.min(a, b);
    }

    private static double light(Color color) {
      double[] part = {color.getRed() / 255.0, color.getGreen() / 255.0, color.getBlue() / 255.0};
      for (int i = 0; i < 3; i++) part[i] = part[i] <= .03928 ? part[i] / 12.92 : Math.pow((part[i] + .055) / 1.055, 2.4);
      return .2126 * part[0] + .7152 * part[1] + .0722 * part[2];
    }

    @Override
    protected void paintComponent(Graphics graphics) {
      Graphics2D g = MenuStyle.smooth(graphics);
      Color plate = plate();
      UiKit.frame(g, 0, 0, getWidth(), getHeight(), 16, current ? 3 : 1.5,
          current ? Theme.Tone.ACCENT.color() : Theme.blend(plate, Color.WHITE, .25f), plate);
      g.dispose();
      super.paintComponent(graphics);
    }

    private record Hero(int number, PlayerColor color) implements Icon {
      public int getIconWidth() { return 32; }

      public int getIconHeight() { return 32; }

      public void paintIcon(Component c, Graphics graphics, int x, int y) {
        Graphics2D g = MenuStyle.smooth(graphics);
        BoardPanel.paintHero(g, number, Theme.player(color), x + 16, y + 17, 25, false);
        g.dispose();
      }
    }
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
