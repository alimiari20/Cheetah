package view;

import static view.Theme.Tone.*;

import java.awt.*;
import java.util.List;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import view.RulesMap.Kind;
import view.RulesMap.Topic;

/** The rules of one special mode, Ludo x Jackaroo or the cheetah, as a map: a stop under the mouse tells its rule in short, a press shows it on a board. */
final class RulesMapPage extends JPanel {
    private final List<Topic> topics;
    private final JLabel heading = Theme.label("", 22, Font.BOLD, ACCENT);
    private final JTextArea rule = UiKit.area("", 4), usual = UiKit.area("", 1);
    private final RulesScene scene = new RulesScene(this::about);
    private final RulesTrail trail;
    private int selected;

    RulesMapPage(boolean cheetah) {
        super(new BorderLayout(16, 10));
        setOpaque(false);
        topics = cheetah ? RulesMap.cheetah() : RulesMap.jackaroo();
        trail = new RulesTrail(topics, cheetah, this::select);
        add(trail, BorderLayout.CENTER);

        for (JTextArea text : new JTextArea[]{rule, usual}) {
            text.setEditable(false);
            text.setFocusable(false);
            text.setOpaque(false);
            text.setBorder(null);
            text.setFont(Theme.font(15, text == rule ? Font.PLAIN : Font.BOLD));
        }
        Theme.foreground(usual, ACCENT);
        scene.setPreferredSize(new Dimension(220, 220));
        JPanel card = new UiKit.GlassCard(new BorderLayout(0, 8));
        card.setBorder(new EmptyBorder(12, 16, 14, 16));
        card.add(heading, BorderLayout.NORTH);
        JPanel words = UiKit.transparent(new BorderLayout(0, 10));
        words.add(scene, BorderLayout.NORTH);
        JPanel texts = UiKit.transparent(new BorderLayout(0, 10));
        texts.add(rule, BorderLayout.NORTH);
        texts.add(usual, BorderLayout.CENTER);
        words.add(texts, BorderLayout.CENTER);
        card.add(words, BorderLayout.CENTER);
        JPanel walk = UiKit.transparent(new GridLayout(1, 2, 8, 0));
        JButton back = Theme.button("", false), next = Theme.button("", true);
        back.addActionListener(event -> select(selected - 1));
        next.addActionListener(event -> select(selected + 1));
        walk.add(back);
        walk.add(next);
        card.add(walk, BorderLayout.SOUTH);
        JPanel column = UiKit.transparent(new BorderLayout());
        column.add(FitWidthPanel.scroll(card));
        column.setPreferredSize(new Dimension(370, 400));
        add(column, BorderLayout.LINE_END);
        Messages.bind(this, () -> {
            back.setText(TeamBoard.t("Back", "הקודם"));
            next.setText(TeamBoard.t("Next", "הבא"));
            show(topic());
        });
        select(0);
    }

    /** Fills the game window until the back arrow or Escape is pressed. */
    static void open(Window owner, boolean cheetah) {
        if (cheetah) Dialogs.showPage(owner, new RulesMapPage(true), "EVERYONE VS THE CHEETAH");
        else Dialogs.showPage(owner, new RulesMapPage(false), "LUDO X JACKAROO");
    }

    Topic topic() { return topics.get(selected); }
    RulesTrail trail() { return trail; }
    RulesScene scene() { return scene; }

    void select(int index) {
        selected = Math.floorMod(index, topics.size());
        show(topic());
        trail.go(selected);
        scene.play(topic());
    }

    private void show(Topic topic) {
        heading.setText(topic.heading());
        rule.setText(topic.rule());
        usual.setText(topic.regular());
        revalidate();
    }

    /** A press on a square of the small board leads to the rule about such squares. */
    private void about(Kind kind) {
        for (int i = 0; i < topics.size(); i++)
            if (topics.get(i).kind() == kind) {
                select(i);
                return;
            }
    }
}
