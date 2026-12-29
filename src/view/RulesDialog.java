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
        body.add(UiKit.title("HOW TO PLAY", 25), BorderLayout.NORTH);

        var text = UiKit.area("", 16);
        text.setEditable(false);
        Messages.bind(text, () -> text.setText(Messages.get(rules) + "\n\n" + Messages.get(AWAY_RULE) + "\n\n"
                + TutorialScript.LOSE_NEXT_TURN_RULE.in(Messages.isHebrew()) + "\n\n"
                + TutorialScript.OPPONENT_BACKWARD_RULE.in(Messages.isHebrew())));
        var scroll = new JScrollPane(text);
        scroll.setPreferredSize(new Dimension(600, 325));
        body.add(scroll, BorderLayout.CENTER);

        var actions = UiKit.transparent(new FlowLayout(FlowLayout.TRAILING, 8, 0));
        var close = Theme.button("CLOSE", false);
        close.addActionListener(e -> dialog.dispose());
        var watch = Theme.button("Watch Tutorial", true);
        watch.addActionListener(e -> new TutorialWindow(dialog).setVisible(true));
        var map = Theme.button("RULES MAP", false);
        map.addActionListener(e -> RulesMapPage.open(dialog, false));
        actions.add(close);
        actions.add(map);
        actions.add(watch);
        body.add(actions, BorderLayout.SOUTH);
        Messages.bind(body, () -> dialog.setTitle(Messages.get("HOW TO PLAY")));
        GlobalHeader.install(dialog, body);
        dialog.getRootPane().setDefaultButton(watch);
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
    }
}
