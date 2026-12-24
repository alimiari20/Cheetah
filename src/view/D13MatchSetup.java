package view;

import java.awt.*;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.*;
import model.*;

/** Four fixed seats, unique colors and reciprocal, explicitly chosen teammates. */
final class D13MatchSetup extends JPanel {
  final JTextField[] fields = new JTextField[4];
  final List<JComboBox<AiLevel>> controllers = new ArrayList<>();
  final List<JComboBox<PlayerColor>> colorBoxes = new ArrayList<>();
  final List<JComboBox<Integer>> partnerBoxes = new ArrayList<>();
  private final PlayerColor[] chosen = PlayerColor.values().clone();
  private final int[] partners = {2, 3, 0, 1};
  private final JLabel[] summary = {
    Theme.label("", 15, Font.BOLD, Theme.Tone.TEXT), Theme.label("", 15, Font.BOLD, Theme.Tone.TEXT)
  };
  private boolean updating;

  D13MatchSetup() {
    super(new BorderLayout(0, 10));
    setBorder(new EmptyBorder(14, 14, 14, 14));
    JPanel top = UiKit.transparent(new GridLayout(0, 1, 0, 4));
    top.add(Theme.label("Choose who plays together", 24, Font.BOLD, Theme.Tone.ACCENT));
    top.add(
        Theme.label(
            "Four players, two teams. Each team has eight heroes.",
            15,
            Font.PLAIN,
            Theme.Tone.TEXT));
    top.add(
        Theme.label(
            "You can play with friends or let the computer fill a seat.",
            14,
            Font.PLAIN,
            Theme.Tone.MUTED));
    add(top, BorderLayout.NORTH);
    JPanel grid = new JPanel(new GridLayout(0, 4, 9, 8));
    for (String title : List.of("Player name", "Hero color", "Who plays?", "Teammate"))
      grid.add(Theme.label(title, 15, Font.BOLD, Theme.Tone.TEXT));
    for (int i = 0; i < 4; i++) {
      final int row = i;
      fields[i] = new JTextField(TeamBoard.t("Player ", "שחקן ") + (i + 1), 12);
      fields[i].setFont(Theme.font(16, Font.PLAIN));
      fields[i]
          .getAccessibleContext()
          .setAccessibleName(TeamBoard.t("Player " + (i + 1) + " name", "שם לשחקן " + (i + 1)));
      grid.add(fields[i]);
      JComboBox<PlayerColor> color = new JComboBox<>(PlayerColor.values());
      color.setSelectedItem(chosen[i]);
      color.setFont(Theme.font(16, Font.PLAIN));
      color
          .getAccessibleContext()
          .setAccessibleName(TeamBoard.t("Player " + (i + 1) + " color", "צבע לשחקן " + (i + 1)));
      color.setRenderer(
          new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                JList<?> list, Object value, int index, boolean selected, boolean focus) {
              super.getListCellRendererComponent(list, value, index, selected, focus);
              if (value instanceof PlayerColor c) {
                setText(Messages.get(c.label()));
                setIcon(new ColorDot(Theme.player(c)));
              }
              return this;
            }
          });
      colorBoxes.add(color);
      grid.add(color);
      JComboBox<AiLevel> who = new JComboBox<>(AiLevel.values());
      who.setSelectedItem(AiLevel.HUMAN);
      who.setFont(Theme.font(15, Font.PLAIN));
      who.getAccessibleContext()
          .setAccessibleName(
              TeamBoard.t(
                  "Player " + (i + 1) + " human or computer", "אדם או מחשב לשחקן " + (i + 1)));
      who.setRenderer(
          new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                JList<?> list, Object value, int index, boolean selected, boolean focus) {
              super.getListCellRendererComponent(list, value, index, selected, focus);
              if (value instanceof AiLevel a)
                setText(
                    Messages.get(
                        switch (a) {
                          case HUMAN -> "Person";
                          case EASY -> "Computer (easy)";
                          case MEDIUM -> "Computer (medium)";
                          case HARD -> "Computer (hard)";
                        }));
              return this;
            }
          });
      controllers.add(who);
      grid.add(who);
      JComboBox<Integer> mate = new JComboBox<>();
      for (int j = 0; j < 4; j++) if (j != i) mate.addItem(j);
      mate.setSelectedItem(partners[i]);
      mate.setFont(Theme.font(15, Font.PLAIN));
      mate.getAccessibleContext()
          .setAccessibleName(
              TeamBoard.t("Player " + (i + 1) + " teammate", "שותף לשחקן " + (i + 1)));
      mate.setRenderer(
          new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                JList<?> list, Object value, int index, boolean selected, boolean focus) {
              super.getListCellRendererComponent(list, value, index, selected, focus);
              if (value instanceof Integer seat) {
                setText(TeamBoard.t("P", "ש") + (seat + 1) + " · " + seatName(seat));
                setIcon(new ColorDot(Theme.player(chosen[seat])));
              }
              return this;
            }
          });
      mate.setPreferredSize(new Dimension(155, 40));
      partnerBoxes.add(mate);
      grid.add(mate);
      color.addActionListener(
          e -> {
            if (updating) return;
            PlayerColor next = (PlayerColor) color.getSelectedItem();
            if (next == null) return;
            for (int j = 0; j < 4; j++)
              if (j != row && chosen[j] == next) {
                chosen[j] = chosen[row];
                break;
              }
            chosen[row] = next;
            refresh();
          });
      mate.addActionListener(
          e -> {
            if (updating) return;
            Integer j = (Integer) mate.getSelectedItem();
            if (j == null || j == row) return;
            partners[row] = j;
            partners[j] = row;
            int a = -1, b = -1;
            for (int k = 0; k < 4; k++)
              if (k != row && k != j) {
                if (a < 0) a = k;
                else b = k;
              }
            partners[a] = b;
            partners[b] = a;
            refresh();
          });
      fields[i]
          .getDocument()
          .addDocumentListener(
              new DocumentListener() {
                public void insertUpdate(DocumentEvent e) {
                  refresh();
                }

                public void removeUpdate(DocumentEvent e) {
                  refresh();
                }

                public void changedUpdate(DocumentEvent e) {
                  refresh();
                }
              });
    }
    add(grid, BorderLayout.CENTER);
    JPanel bottom = UiKit.transparent(new BorderLayout(0, 7));
    bottom.add(
        Theme.label(
            "Choosing a teammate pairs both players. Picking a used color swaps colors.",
            13,
            Font.PLAIN,
            Theme.Tone.MUTED),
        BorderLayout.NORTH);
    JPanel pairCards = UiKit.transparent(new GridLayout(1, 2, 10, 0));
    for (int t = 0; t < 2; t++) {
      JPanel card = new UiKit.GlassCard(new BorderLayout(0, 4));
      card.setBorder(new EmptyBorder(10, 12, 10, 12));
      card.add(
          Theme.label("TEAM " + (t + 1), 14, Font.BOLD, Theme.Tone.ACCENT), BorderLayout.NORTH);
      card.add(summary[t]);
      pairCards.add(card);
    }
    bottom.add(pairCards, BorderLayout.CENTER);
    add(bottom, BorderLayout.SOUTH);
    refresh();
  }

  boolean validNames() {
    var seen = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
    for (var field : fields) {
      String n = field.getText().strip();
      if (n.isEmpty()
          || n.length() > 24
          || n.codePoints().anyMatch(Character::isISOControl)
          || !seen.add(n)) return false;
    }
    return true;
  }

  private String seatName(int i) {
    String s = fields[i].getText().trim();
    return s.isEmpty()
        ? TeamBoard.t("Player ", "שחקן ") + (i + 1)
        : s.length() > 100 ? s.substring(0, 100) : s;
  }

  private String shortName(int i) {
    String n = seatName(i);
    return n.length() <= 12 ? n : n.substring(0, 11) + "…";
  }

  private String pair(int a, int b) {
    return shortName(a)
        + " ("
        + Messages.get(chosen[a].label())
        + ") + "
        + shortName(b)
        + " ("
        + Messages.get(chosen[b].label())
        + ")";
  }

  private void refresh() {
    updating = true;
    try {
      for (int i = 0; i < 4; i++) {
        colorBoxes.get(i).setSelectedItem(chosen[i]);
        partnerBoxes.get(i).setSelectedItem(partners[i]);
        partnerBoxes.get(i).repaint();
      }
      int a = -1, b = -1;
      for (int i = 1; i < 4; i++)
        if (i != partners[0]) {
          if (a < 0) a = i;
          else b = i;
        }
      Messages.bind(summary[0], () -> summary[0].setText(pair(0, partners[0])));
      int first = a, second = b;
      Messages.bind(summary[1], () -> summary[1].setText(pair(first, second)));
      summary[0].setToolTipText(seatName(0) + " + " + seatName(partners[0]));
      summary[1].setToolTipText(seatName(a) + " + " + seatName(b));
    } finally {
      updating = false;
    }
  }

  List<String> names() {
    List<String> n = new ArrayList<>();
    for (int i = 0; i < 4; i++) n.add(seatName(i));
    return List.copyOf(n);
  }

  List<PlayerColor> colors() {
    return List.copyOf(Arrays.asList(chosen));
  }

  Map<PlayerColor, AiLevel> controls() {
    Map<PlayerColor, AiLevel> m = new EnumMap<>(PlayerColor.class);
    for (int i = 0; i < 4; i++) m.put(chosen[i], (AiLevel) controllers.get(i).getSelectedItem());
    return Map.copyOf(m);
  }

  Map<PlayerColor, Integer> membership() {
    Map<PlayerColor, Integer> m = new EnumMap<>(PlayerColor.class);
    for (int i = 0; i < 4; i++) m.put(chosen[i], i == 0 || i == partners[0] ? 1 : 2);
    return Map.copyOf(m);
  }

  private record ColorDot(Color color) implements Icon {
    public int getIconWidth() {
      return 16;
    }

    public int getIconHeight() {
      return 16;
    }

    public void paintIcon(Component c, Graphics g, int x, int y) {
      g.setColor(color);
      g.fillOval(x + 1, y + 1, 14, 14);
    }
  }
}
