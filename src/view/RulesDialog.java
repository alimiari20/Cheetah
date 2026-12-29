package view;

import model.TutorialScript;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

final class RulesDialog {
    private RulesDialog() {}

    static final String AWAY_RULE = "Leaving for a moment? Press SWAP on your player card, or choose "
            + "Players in the Game menu. The AI plays your pieces from the same position until you press I'M BACK, "
            + "and then you see what happened. At least one player must stay. You choose how strong it plays: Beginner, Regular or Pro. "
            + "If a player misses two turns in a row, the game asks at the next turn, and without an answer Regular takes over.";

    static void show(GameFrame owner, String rules) {
        var dialog = GameDialog.page(owner, "HOW TO PLAY");
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        var body = new UiKit.GradientPage(new BorderLayout(10, 12));
        body.setBorder(new EmptyBorder(14, 20, 16, 20));

        var text = UiKit.area("", 16);
        text.setEditable(false);
        Messages.bind(text, () -> {
            text.setText(Messages.get(rules) + "\n\n" + Messages.get(AWAY_RULE) + "\n\n"
                + TutorialScript.LOSE_NEXT_TURN_RULE.in(Messages.isHebrew()) + "\n\n"
                + TutorialScript.OPPONENT_BACKWARD_RULE.in(Messages.isHebrew()));
            text.setCaretPosition(0);                                      // the first rule is on top
        });
        var scroll = new JScrollPane(text);
        scroll.setPreferredSize(new Dimension(600, 325));
        var regular = UiKit.transparent(new BorderLayout(0, 6));
        regular.add(Theme.label("Regular Ludo rules", 17, Font.BOLD, Theme.Tone.ACCENT), BorderLayout.NORTH);
        regular.add(scroll, BorderLayout.CENTER);
        body.add(regular, BorderLayout.CENTER);

        var watch = Theme.button("Watch Tutorial", true);
        watch.addActionListener(e -> new TutorialWindow(dialog).setVisible(true));
        var jackaroo = Theme.button("OPEN MAP", false);
        jackaroo.addActionListener(e -> RulesMapPage.open(dialog, false));
        var cheetah = Theme.button("OPEN MAP", false);
        cheetah.addActionListener(e -> RulesMapPage.open(dialog, true));
        var games = UiKit.transparent(new GridLayout(1, 3, 12, 0));
        games.add(game("REGULAR LUDO", watch));
        games.add(game("LUDO X JACKAROO", jackaroo));
        games.add(game(CheetahCard.NAME, cheetah));
        var top = UiKit.transparent(new BorderLayout(0, 10));
        top.add(UiKit.title("HOW TO PLAY", 25), BorderLayout.NORTH);
        top.add(games, BorderLayout.CENTER);
        body.add(top, BorderLayout.NORTH);

        var actions = UiKit.transparent(new FlowLayout(FlowLayout.TRAILING, 8, 0));
        var close = Theme.button("CLOSE", false);
        close.addActionListener(e -> dialog.dispose());
        actions.add(close);
        body.add(actions, BorderLayout.SOUTH);
        Messages.bind(body, () -> dialog.setTitle(Messages.get("HOW TO PLAY")));
        GlobalHeader.install(dialog, body);
        dialog.getRootPane().setDefaultButton(watch);
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
    }

    /** One of the three games with the button that explains it. */
    private static JPanel game(String name, JButton button) {
        var card = new UiKit.GlassCard(new BorderLayout(0, 8));
        card.setBorder(new EmptyBorder(10, 14, 12, 14));
        var title = Theme.label(name, 14, Font.BOLD, Theme.Tone.TEXT);
        title.setHorizontalAlignment(SwingConstants.CENTER);
        card.add(title, BorderLayout.NORTH);
        card.add(button, BorderLayout.CENTER);
        Messages.bind(card, () -> button.getAccessibleContext().setAccessibleDescription(Messages.get(name)));
        return card;
    }
}
