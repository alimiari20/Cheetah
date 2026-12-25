package view;

import java.awt.*;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import model.*;

/** The page where two teams get their names, and each of their players a name, a color and a human or computer. */
final class D13MatchSetup extends JPanel {
  private static final int LONGEST_NAME = 24, LONGEST_TEAM = 20;

  /** Seats 0 and 1 play for team 1, seats 2 and 3 for team 2. */
  final JTextField[] fields = new JTextField[4];
  final JTextField[] teamFields = new JTextField[2];
  final List<JComboBox<AiLevel>> controllers = new ArrayList<>();
  final List<Map<PlayerColor, JToggleButton>> colorButtons = new ArrayList<>();
  final DeluxeButton start = new DeluxeButton("Start match", null, true, 20, this::begin);

  /** Runs when the names are valid and the start button is pressed. */
  Runnable onStart = () -> {};

  private final PlayerColor[] chosen = {
    PlayerColor.RED, PlayerColor.YELLOW, PlayerColor.GREEN, PlayerColor.BLUE
  };
  private final JLabel problem = Theme.label(" ", 15, Font.BOLD, Theme.Tone.TEXT);
  private final JLabel[] captions = new JLabel[4];
  private final Portrait[] portraits = new Portrait[4];

  D13MatchSetup() {
    this(new PlayerQueue());
  }

  D13MatchSetup(PlayerQueue queue) {
    super(new BorderLayout(0, 10));
    setOpaque(false);
    setBorder(new EmptyBorder(10, 22, 14, 22));
    JPanel top = UiKit.transparent(new GridLayout(0, 1, 0, 2));
    top.add(centered(Theme.label("Choose your teams", 25, Font.BOLD, Theme.Tone.ACCENT)));
    top.add(
        centered(
            Theme.label(
                "Name each team, then its two players. Pick a marble for each player's color.",
                14,
                Font.PLAIN,
                Theme.Tone.TEXT)));
    add(top, BorderLayout.NORTH);
    JPanel teams = UiKit.transparent(new GridBagLayout());
    GridBagConstraints cell = new GridBagConstraints();
    cell.fill = GridBagConstraints.BOTH;
    cell.weighty = 1;
    cell.weightx = 1;
    teams.add(team(0), cell);
    cell.weightx = 0;
    teams.add(new JackarooArt.Versus(), cell);
    cell.weightx = 1;
    teams.add(team(1), cell);
    add(FitWidthPanel.scroll(teams), BorderLayout.CENTER);
    JPanel bottom = UiKit.transparent(new BorderLayout(0, 4));
    bottom.add(centered(problem), BorderLayout.NORTH);
    JPanel holder = UiKit.transparent(new FlowLayout(FlowLayout.CENTER, 0, 0));
    holder.add(PlayerQueuePanel.button(queue, this::names, fields, controllers));
    holder.add(start);
    bottom.add(holder, BorderLayout.CENTER);
    add(bottom, BorderLayout.SOUTH);
    refresh();
  }

  private static JLabel centered(JLabel label) {
    label.setHorizontalAlignment(SwingConstants.CENTER);
    return label;
  }

  private JPanel team(int team) {
    JPanel card = new UiKit.GlassCard(new GridBagLayout(), 34);
    card.setBorder(new EmptyBorder(14, 18, 16, 18));
    GridBagConstraints line = new GridBagConstraints();
    line.gridx = 0;
    line.weightx = 1;
    line.weighty = 1;
    line.fill = GridBagConstraints.HORIZONTAL;
    JPanel name = UiKit.transparent(new BorderLayout(0, 4));
    JLabel caption = Theme.label("", 14, Font.BOLD, Theme.Tone.ACCENT);
    Messages.bind(
        caption, () -> caption.setText(TeamBoard.t("Team name", "שם הקבוצה") + " · " + (team + 1)));
    name.add(caption, BorderLayout.NORTH);
    teamFields[team] =
        field(20, Font.BOLD, () -> TeamBoard.team(team + 1, ""), () -> caption.getText());
    name.add(teamFields[team], BorderLayout.CENTER);
    card.add(name, line);
    line.insets = new Insets(12, 0, 0, 0);
    card.add(player(2 * team), line);
    card.add(player(2 * team + 1), line);
    return card;
  }

  private JPanel player(int seat) {
    captions[seat] = Theme.label("", 13, Font.BOLD, Theme.Tone.MUTED);
    fields[seat] =
        field(
            16,
            Font.PLAIN,
            () -> defaultName(seat),
            () -> TeamBoard.t("Player " + (seat + 1) + " name", "שם לשחקן " + (seat + 1)));
    JPanel marbles = UiKit.transparent(new GridLayout(1, 4, 2, 0));
    ButtonGroup group = new ButtonGroup();
    Map<PlayerColor, JToggleButton> buttons = new EnumMap<>(PlayerColor.class);
    for (PlayerColor color : PlayerColor.values()) {
      var button = new MarbleButton(seat, color);
      button.addActionListener(event -> choose(seat, color));
      group.add(button);
      buttons.put(color, button);
      marbles.add(button);
    }
    colorButtons.add(buttons);
    JComboBox<AiLevel> who = new JComboBox<>(AiLevel.values());
    who.setSelectedItem(AiLevel.HUMAN);
    who.setFont(Theme.font(14, Font.PLAIN));
    Messages.renderCombo(who);
    controllers.add(who);
    Messages.bind(
        marbles,
        () ->
            who.getAccessibleContext()
                .setAccessibleName(
                    TeamBoard.t(
                        "Player " + (seat + 1) + " human or computer", "אדם או מחשב לשחקן " + (seat + 1))));
    JPanel choices = UiKit.transparent(new BorderLayout(0, 4));
    choices.add(marbles, BorderLayout.LINE_START);
    choices.add(who, BorderLayout.SOUTH);
    JPanel text = UiKit.transparent(new BorderLayout(0, 4));
    text.add(captions[seat], BorderLayout.NORTH);
    text.add(fields[seat], BorderLayout.CENTER);
    text.add(choices, BorderLayout.SOUTH);
    JPanel row = UiKit.transparent(new BorderLayout(12, 0));
    portraits[seat] = new Portrait(seat);
    row.add(portraits[seat], BorderLayout.LINE_START);
    row.add(text, BorderLayout.CENTER);
    return row;
  }

  private JTextField field(
      int size, int style, java.util.function.Supplier<String> hint, java.util.function.Supplier<String> spoken) {
    var field = new RoundField(hint);
    field.setFont(Theme.font(size, style));
    Theme.foreground(field, Theme.Tone.TEXT);
    Theme.textSelection(field);
    Messages.bind(field, () -> field.getAccessibleContext().setAccessibleName(spoken.get()));
    field.addActionListener(event -> field.transferFocus());   // Enter goes on to the next field
    field
        .getDocument()
        .addDocumentListener(
            new javax.swing.event.DocumentListener() {
              public void insertUpdate(javax.swing.event.DocumentEvent e) {
                Messages.set(problem, " ");
              }

              public void removeUpdate(javax.swing.event.DocumentEvent e) {
                Messages.set(problem, " ");
              }

              public void changedUpdate(javax.swing.event.DocumentEvent e) {}
            });
    return field;
  }

  /** A color that another player has is swapped, so all four always differ. */
  void choose(int seat, PlayerColor color) {
    for (int other = 0; other < 4; other++)
      if (other != seat && chosen[other] == color) chosen[other] = chosen[seat];
    chosen[seat] = color;
    refresh();
  }

  private void refresh() {
    for (int i = 0; i < 4; i++) {
      final int seat = i;
      colorButtons.get(i).get(chosen[i]).setSelected(true);
      portraits[i].repaint();
      Messages.bind(
          captions[i],
          () -> captions[seat].setText(defaultName(seat) + " · " + Messages.get(chosen[seat].label())));
    }
  }

  private void begin() {
    if (!validNames()) {
      Messages.set(problem, "Enter four different names, up to 24 characters each.");
      return;
    }
    if (!validTeams()) {
      Messages.set(problem, "Enter two different team names, up to 20 characters each.");
      return;
    }
    onStart.run();
  }

  boolean validNames() {
    return valid(names(), LONGEST_NAME);
  }

  boolean validTeams() {
    return valid(List.of(TeamBoard.team(1, teamNames().get(0)), TeamBoard.team(2, teamNames().get(1))), LONGEST_TEAM);
  }

  private static boolean valid(List<String> names, int longest) {
    var seen = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
    for (String name : names)
      if (name.length() > longest || name.codePoints().anyMatch(Character::isISOControl) || !seen.add(name))
        return false;
    return true;
  }

  private static String defaultName(int seat) {
    return TeamBoard.t("Player ", "שחקן ") + (seat + 1);
  }

  /** The names in seat order; an empty field stands for "Player 1" and so on. */
  List<String> names() {
    List<String> names = new ArrayList<>();
    for (int i = 0; i < 4; i++) {
      String name = fields[i].getText().strip();
      names.add(name.isEmpty() ? defaultName(i) : name);
    }
    return List.copyOf(names);
  }

  /** The names of both teams as typed; an empty one stays empty and is shown as "Team 1" in the language of the moment. */
  List<String> teamNames() {
    return List.of(teamFields[0].getText().strip(), teamFields[1].getText().strip());
  }

  List<PlayerColor> colors() {
    return List.of(chosen);
  }

  Map<PlayerColor, AiLevel> controls() {
    Map<PlayerColor, AiLevel> controls = new EnumMap<>(PlayerColor.class);
    for (int i = 0; i < 4; i++) controls.put(chosen[i], (AiLevel) controllers.get(i).getSelectedItem());
    return Map.copyOf(controls);
  }

  Map<PlayerColor, Integer> membership() {
    Map<PlayerColor, Integer> membership = new EnumMap<>(PlayerColor.class);
    for (int i = 0; i < 4; i++) membership.put(chosen[i], i / 2 + 1);
    return Map.copyOf(membership);
  }

  /** A text field with round ends that shows, while it is empty, the name that will be used. */
  private static final class RoundField extends JTextField {
    private final java.util.function.Supplier<String> hint;

    RoundField(java.util.function.Supplier<String> hint) {
      super(6);
      this.hint = hint;
      setOpaque(false);
      setBorder(new EmptyBorder(8, 16, 8, 16));
      addFocusListener(
          new java.awt.event.FocusAdapter() {
            @Override
            public void focusGained(java.awt.event.FocusEvent e) {
              repaint();
            }

            @Override
            public void focusLost(java.awt.event.FocusEvent e) {
              repaint();
            }
          });
    }

    /** In a narrow window the field gets narrower, but never too low for its text. */
    @Override
    public Dimension getMinimumSize() {
      return new Dimension(80, getPreferredSize().height);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
      Graphics2D g = MenuStyle.smooth(graphics);
      Color edge = (hasFocus() ? Theme.Tone.PRIMARY_EDGE : Theme.Tone.BORDER).color();
      UiKit.frame(g, 0, 0, getWidth(), getHeight(), getHeight(), hasFocus() ? 2 : 1.5, edge, Theme.Tone.BACKGROUND.color());
      if (getText().isEmpty()) {
        g.setFont(getFont());
        g.setColor(Theme.Tone.MUTED.color());
        FontMetrics metrics = g.getFontMetrics();
        int x = getComponentOrientation().isLeftToRight() ? 16 : getWidth() - 16 - metrics.stringWidth(hint.get());
        g.drawString(hint.get(), x, (getHeight() - metrics.getHeight()) / 2 + metrics.getAscent());
      }
      g.dispose();
      super.paintComponent(graphics);
    }
  }

  /** One of the four marbles that choose the color of a player. */
  private static final class MarbleButton extends JToggleButton {
    private final PlayerColor color;

    MarbleButton(int seat, PlayerColor color) {
      this.color = color;
      setPreferredSize(new Dimension(36, 36));
      setOpaque(false);
      setContentAreaFilled(false);
      setBorderPainted(false);
      setFocusPainted(false);
      setRolloverEnabled(true);
      setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
      Messages.bind(
          this,
          () -> {
            String name = Messages.get(color.label());
            setToolTipText(name);
            getAccessibleContext()
                .setAccessibleName(
                    TeamBoard.t("Player " + (seat + 1) + " color: ", "צבע לשחקן " + (seat + 1) + ": ") + name);
          });
    }

    @Override
    protected void paintComponent(Graphics graphics) {
      Graphics2D g = MenuStyle.smooth(graphics);
      double side = Math.min(getWidth(), getHeight()), x = getWidth() / 2.0, y = getHeight() / 2.0;
      if (isSelected() || hasFocus()) {
        double ring = side - 3;
        g.setColor((isSelected() ? Theme.Tone.PRIMARY : Theme.Tone.MUTED).color());
        g.setStroke(new BasicStroke(isSelected() ? 3 : 1.5f));
        g.draw(new java.awt.geom.Ellipse2D.Double(x - ring / 2, y - ring / 2, ring, ring));
      }
      if (isSelected() && hasFocus()) {
        g.setColor(Theme.Tone.TEXT.color());
        g.setStroke(new BasicStroke(1));
        g.draw(new java.awt.geom.Ellipse2D.Double(x - side / 2 + 4, y - side / 2 + 4, side - 8, side - 8));
      }
      double size = side * (isSelected() || getModel().isRollover() ? .68 : .52);
      JackarooArt.marble(g, x, y, size, Theme.player(color));
      g.dispose();
    }
  }

  /** The hero of a player in the chosen color. */
  private final class Portrait extends JComponent {
    private final int seat;

    Portrait(int seat) {
      this.seat = seat;
      setPreferredSize(new Dimension(86, 126));
    }

    @Override
    protected void paintComponent(Graphics graphics) {
      Graphics2D g = MenuStyle.smooth(graphics);
      Color team = Theme.player(chosen[seat]);
      int w = getWidth(), h = Math.min(getHeight(), 132), y = (getHeight() - h) / 2;
      UiKit.frame(g, 0, y, w, h, 26, 2.5, team, Theme.blend(team, Theme.Tone.BACKGROUND.color(), .72f));
      boolean archer = seat == 2;   // the bow reaches further out than the other weapons
      BoardPanel.paintHero(g, seat, team, w * (archer ? .45 : .5), y + h / 2.0 + 2, w * (archer ? .74 : .82), false);
      g.dispose();
    }
  }
}
