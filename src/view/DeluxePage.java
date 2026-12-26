package view;

import java.awt.*;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** The pages of the 2 vs 2 mode around a match. They fill the game window and have its back arrow (see GameDialog). */
final class DeluxePage {
  static final String NAME = "LUDO X JACKAROO";

  /** What the player chose on the first page; BACK is also the answer when it is closed. */
  enum Choice { BACK, NEW_MATCH, RESUME, PRACTICE }

  private DeluxePage() {}

  /** Fills the window with this body; {@code fill} gets the page to put its buttons to work. */
  static void show(Window owner, String title, JComponent body, int width, int height, Consumer<GameDialog> fill) {
    GameDialog page = GameDialog.page(owner, title);
    page.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
    page.getRootPane()
        .registerKeyboardAction(
            event -> page.goBack(), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
    fill.accept(page);
    GlobalHeader.install(page, body);
    page.setSize(width, height);
    page.setLocationRelativeTo(owner);
    page.setVisible(true);
  }

  /** The first page of the mode: a new match, a saved one, or the practice lesson. */
  static Choice start(Window owner) {
    Choice[] choice = {Choice.BACK};
    JPanel body = UiKit.transparent(new GridLayout(1, 2, 26, 0));
    body.setBorder(new EmptyBorder(16, 26, 24, 26));
    body.putClientProperty(SunsetScene.CHEETAH, .73);
    JPanel card = new UiKit.GlassCard(new GridBagLayout(), 34);
    card.setBorder(new EmptyBorder(22, 28, 26, 28));
    GridBagConstraints line = new GridBagConstraints();
    line.gridx = 0;
    line.weightx = 1;
    line.fill = GridBagConstraints.HORIZONTAL;
    card.add(centered(NAME, 27, Theme.Tone.ACCENT), line);
    line.insets = new Insets(4, 0, 0, 0);
    card.add(centered("2 VS 2  •  DELUXE", 16, Theme.Tone.TEXT), line);
    line.insets = new Insets(10, 0, 8, 0);
    card.add(centered("Two teams, eight heroes each.", 14, Theme.Tone.MUTED), line);
    line.insets = new Insets(12, 0, 0, 0);
    DeluxeButton[] buttons = new DeluxeButton[3];
    show(
        owner,
        NAME,
        body,
        1040,
        560,
        page -> {
          Choice[] choices = {Choice.NEW_MATCH, Choice.RESUME, Choice.PRACTICE};
          String[][] text = {
            {"New match", "Name your teams and choose your heroes"},
            {"Resume", "Continue a saved match"},
            {"Practice", "Learn it in three short turns"}
          };
          for (int i = 0; i < choices.length; i++) {
            Choice answer = choices[i];
            buttons[i] =
                new DeluxeButton(
                    text[i][0],
                    text[i][1],
                    i == 0,
                    i == 0 ? 20 : 17,
                    () -> {
                      choice[0] = answer;
                      page.dispose();
                    });
            card.add(buttons[i], line);
          }
          JPanel middle = UiKit.transparent(new GridBagLayout());
          GridBagConstraints wide = new GridBagConstraints();
          wide.weightx = 1;
          wide.fill = GridBagConstraints.HORIZONTAL;
          middle.add(card, wide);
          body.add(FitWidthPanel.scroll(middle));
          body.add(UiKit.transparent());                   // the cheetah of the scenery sits on this side
          page.getRootPane().setDefaultButton(buttons[0]);
        });
    return choice[0];
  }

  /** The end of a match: true for a rematch, false for the main menu. */
  static boolean victory(Window owner, String team, String players, String result, java.util.List<Color> colors) {
    boolean[] again = {false};
    JPanel body = UiKit.transparent(new GridBagLayout());
    body.setBorder(new EmptyBorder(14, 26, 20, 26));
    JPanel card = new UiKit.GlassCard(new GridBagLayout(), 34);
    card.setBorder(new EmptyBorder(22, 40, 26, 40));
    GridBagConstraints line = new GridBagConstraints();
    line.gridx = 0;
    line.weightx = 1;
    line.fill = GridBagConstraints.HORIZONTAL;
    card.add(centered("★   VICTORY   ★", 30, Theme.Tone.ACCENT), line);
    line.insets = new Insets(8, 0, 0, 0);
    card.add(plain(team, 28), line);
    card.add(plain(players, 18), line);
    card.add(new JackarooArt.Winners(colors), line);
    for (String part : result.split("\n")) card.add(plain(part, 16), line);
    line.insets = new Insets(16, 0, 0, 0);
    show(
        owner,
        "★ VICTORY ★",
        body,
        760,
        590,
        page -> {
          JPanel buttons = UiKit.transparent(new GridLayout(1, 2, 14, 0));
          var rematch =
              new DeluxeButton(
                  "Rematch",
                  null,
                  true,
                  18,
                  () -> {
                    again[0] = true;
                    page.dispose();
                  });
          buttons.add(rematch);
          buttons.add(new DeluxeButton("Main menu", null, false, 18, page::dispose));
          card.add(buttons, line);
          GridBagConstraints all = new GridBagConstraints();
          all.weightx = all.weighty = 1;
          all.fill = GridBagConstraints.BOTH;
          body.add(FitWidthPanel.scroll(card), all);
          page.getRootPane().setDefaultButton(rematch);
        });
    return again[0];
  }

  private static JLabel centered(String text, int size, Theme.Tone tone) {
    JLabel label = Theme.label(text, size, Font.BOLD, tone);
    label.setHorizontalAlignment(SwingConstants.CENTER);
    return label;
  }

  /** Names typed by the players are shown as they are, never translated. */
  private static JLabel plain(String text, int size) {
    JLabel label = centered("", size, Theme.Tone.TEXT);
    Messages.bind(label, () -> label.setText(text));
    return label;
  }
}
