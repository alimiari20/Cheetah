package view;

import java.awt.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import model.D13Game;

/** Shared beginner language and session-wide accessibility preferences. */
final class FamilySettings {
  static boolean sound = true, music = false, large = true, reduced = false, slow = false;

  private FamilySettings() {}

  static boolean privateAnswers;

  static void privateAnswers(boolean enabled) {
    privateAnswers = enabled;
    var prefs = Theme.preferences();
    prefs.putBoolean("privateAnswers", enabled);
    model.SavedSettings.flush(prefs);
  }

  static void load(java.util.prefs.Preferences p) {
    privateAnswers = p.getBoolean("privateAnswers", false);
    sound = p.getBoolean("team.sound", true);
    music = p.getBoolean("team.music", false);
    large = p.getBoolean("team.large", true);
    reduced = p.getBoolean("team.reduced", false);
    slow = p.getBoolean("team.slow", false);
  }

  static void store(java.util.prefs.Preferences p) {
    p.putBoolean("privateAnswers", privateAnswers);
    p.putBoolean("team.sound", sound);
    p.putBoolean("team.music", music);
    p.putBoolean("team.large", large);
    p.putBoolean("team.reduced", reduced);
    p.putBoolean("team.slow", slow);
  }

  static String title(D13Game.Face f) {
    if (Messages.isHebrew()) return f.symbol() + " · תוצאת הקובייה";
    return switch (f) {
      case A -> "A · Leave castle";
      case FOUR -> "4 · Move back";
      case FIVE -> "5 · Move a hero";
      case SIX -> "6 · Extra roll";
      case SEVEN -> "7 · Share steps";
      case TEN -> "10 · Move or skip";
      case J -> "J · Swap places";
      case Q -> "Q · Move 12";
      case K -> "K · Move 13";
      default -> f.symbol() + " · Move forward";
    };
  }

  static String describe(D13Game.Face f) {
    if (Messages.isHebrew())
      return switch (f) {
        case A -> "יוצאים מהטירה או מתקדמים צעד אחד או 11.";
        case FOUR -> "חוזרים ארבעה צעדים לאחור.";
        case FIVE -> "הזיזו גיבור שלכם או יריב לא מוגן חמישה צעדים.";
        case SIX -> "צאו או התקדמו שש והטילו שוב. שש שלישי ברצף מבוטל.";
        case SEVEN -> "התקדמו שבע או חלקו בין שני גיבורים מהקבוצה.";
        case TEN -> "התקדמו עשר או דלגו על היריב הבא.";
        case J -> "החליפו מקום עם גיבור לא מוגן.";
        case Q -> "התקדמו שנים עשר צעדים.";
        case K -> "צאו או התקדמו 13. יריבים לא מוגנים בדרך חוזרים לטירה.";
        default -> "התקדמו " + f.symbol() + " צעדים.";
      };
    return switch (f) {
      case A -> "Start a hero, or move 1 or 11 spaces.";
      case FOUR -> "Move one hero back 4 spaces.";
      case FIVE -> "Move a friendly hero or an unprotected opponent 5 spaces.";
      case SIX -> "Start a hero or move 6. Roll again! Three sixes ends the turn.";
      case SEVEN -> "Move 7 spaces, or share 7 steps between friendly heroes.";
      case TEN -> "Move 10 spaces or make the next opponent miss a turn.";
      case J -> "Swap places with another unprotected hero.";
      case Q -> "Move one hero forward 12 spaces.";
      case K -> "Start or move 13. Send unprotected opponents in the path back.";
      default -> "Move one hero forward " + f.symbol() + " spaces.";
    };
  }

  static void show(Window owner) {
    JPanel p = new JPanel(new GridLayout(0, 1, 4, 10));
    p.setBorder(new EmptyBorder(8, 8, 8, 8));
    JCheckBox s = new JCheckBox("Sound effects", sound),
        m = new JCheckBox("Background music", music),
        l = new JCheckBox("Larger guidance and move text (recommended)", large),
        r = new JCheckBox("Reduced motion (instant moves)", reduced),
        sl = new JCheckBox("Slow animations", slow),
        privacy = new JCheckBox("Privacy mode: hide my answer until confirmation", privateAnswers),
        d = new JCheckBox("Dark, high-contrast palette", Theme.isDarkMode());
    for (JCheckBox c : new JCheckBox[] {s, m, l, r, sl, d, privacy}) {
      c.setText(Messages.get(c.getText()));
      c.setFont(Theme.font(15, Font.PLAIN));
      p.add(c);
    }
    p.applyComponentOrientation(Messages.orientation());
    if (Dialogs.showConfirmDialog(
            owner,
            p,
            "Game settings",
            JOptionPane.OK_CANCEL_OPTION,
            JOptionPane.PLAIN_MESSAGE)
        == JOptionPane.OK_OPTION) {
      sound = s.isSelected();
      music = m.isSelected();
      large = l.isSelected();
      reduced = r.isSelected();
      slow = sl.isSelected();
      privateAnswers = privacy.isSelected();
      Theme.applyAppearance(d.isSelected());
      var prefs = Theme.preferences();
      store(prefs);
      prefs.putBoolean("darkMode", d.isSelected());
      model.SavedSettings.flush(prefs);
    }
  }

  static void guide(Window owner) {
    JPanel body = new JPanel(new BorderLayout(0, 10));
    body.setBorder(new EmptyBorder(10, 10, 10, 10));
    JTabbedPane pages = new JTabbedPane();
    Theme.background(pages, Theme.Tone.SURFACE);
    String[] headings = {"Your goal", "Your turn", "Dice meanings", "Board & teams"};
    String[] copy = {
      "YOU AND YOUR TEAMMATE WIN TOGETHER.\n\n"
          + "Each player has four heroes in a colored castle. Get all eight heroes on your team to"
          + " HOME in the center of the board.\n\n"
          + "Pick any teammate at setup. There is no time limit. You do not need to memorize the"
          + " rules.",
      "1. Press the gold Roll the die button.\n"
          + "2. Choose a glowing hero, or choose a move from the list. The board shows the"
          + " destination.\n"
          + "3. Press Move selected hero to confirm.\n\n"
          + "Not sure? Help me choose suggests a legal move. You decide whether to play it. If"
          + " there are no moves, press End turn. A, 6 and K are the rolls that can start a hero.",
      "",
      "The star squares protect heroes from capture. Landing on an unprotected opposing hero sends"
          + " it back to its castle. Two opponents on the same square can block your path.\n\n"
          + "A colored path leads to HOME. You need the exact number of steps to finish. Your"
          + " teammate cannot capture your heroes. Use your turns to help them after all four of"
          + " your heroes finish. Each star asks an Easy question. A correct answer advances one"
          + " step and a wrong answer moves back one step when legal."
    };
    if (Messages.isHebrew()) {
      headings = new String[] {"המטרה", "התור", "הקובייה", "הלוח והקבוצות"};
      copy[0] = "כל שחקן מוביל ארבעה גיבורים. הקבוצה שמביאה את כל שמונת הגיבורים הביתה מנצחת.";
      copy[1] =
          "לחצו על הכפתור הזהוב, בחרו גיבור מואר או מהלך מהרשימה ואשרו. אפשר לבקש המלצה למהלך. אם"
              + " אין מהלך לחצו על סיום תור.";
      copy[3] =
          "כוכב מגן מתפיסה ומציג שאלה קלה. תשובה נכונה מקדמת בצעד וטעות מחזירה צעד אם אפשר. שני"
              + " יריבים יחד חוסמים את הדרך. צריך מספר מדויק כדי לסיים. אחרי שכל הגיבורים שלכם בבית"
              + " אפשר לעזור לשותף.";
    }
    StringBuilder rules = new StringBuilder();
    for (var f : D13Game.Face.values())
      rules.append(f.symbol()).append(" — ").append(describe(f)).append('\n').append('\n');
    copy[2] = rules.toString();
    for (int i = 0; i < headings.length; i++) {
      JTextArea a = UiKit.area(copy[i], 12);
      a.setFont(Theme.font(17, Font.PLAIN));
      a.setEditable(false);
      a.setCaretPosition(0);
      pages.addTab(headings[i], new JScrollPane(a));
      pages.setTabComponentAt(i, Theme.label(headings[i], 13, Font.BOLD, i == 0 ? Theme.Tone.ACCENT : Theme.Tone.TEXT));
    }
    pages.addChangeListener(
        event -> {
          for (int i = 0; i < pages.getTabCount(); i++)
            Theme.foreground(
                (JComponent) pages.getTabComponentAt(i),
                i == pages.getSelectedIndex() ? Theme.Tone.ACCENT : Theme.Tone.TEXT);
        });
    body.add(pages, BorderLayout.CENTER);
    JButton practice = Theme.button(TeamBoard.t("Try the practice lesson", "תרגול"), true);
    practice.setPreferredSize(new Dimension(250, 44));
    practice.addActionListener(e -> FirstPlayPractice.open(SwingUtilities.getWindowAncestor(body)));
    body.add(practice, BorderLayout.SOUTH);
    body.setPreferredSize(new Dimension(640, 420));
    body.applyComponentOrientation(Messages.orientation());
    Dialogs.showPage(owner, body, "Learn LUDO 13");
  }
}
