package view;

import static view.Theme.Tone.*;

import java.awt.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import model.Difficulty;

/**
 * Covers the question of a {@link QuestionDialog} until its player is ready, so that the others at the screen can
 * look away. The question is taken out of the window, not only hidden: a screen reader cannot find it either.
 */
final class QuestionCurtain {
    static final String READY = "{0}, ready to answer?", SHOW = "SHOW QUESTION";
    private static final int WIDTH = 540;
    private final JPanel page;
    private final Component[] question;
    private final Object[] places;
    private final JLabel notice = UiKit.sub("");
    private boolean closed = true;

    /** @param show what the button does; it has to call {@link #open} */
    QuestionCurtain(JPanel page, String player, Difficulty difficulty, Runnable show) {
        this.page = page;
        question = page.getComponents();
        places = new Object[question.length];
        var layout = (BorderLayout) page.getLayout();
        for (int i = 0; i < question.length; i++) {
            places[i] = layout.getConstraints(question[i]);
            TextScale.apply(question[i]);                    // remembers the text size it was made with
        }
        page.removeAll();

        JPanel ready = UiKit.transparent(new GridLayout(0, 1));
        JButton button = Theme.button(SHOW, true);
        button.setFont(Theme.font(17, Font.BOLD));
        button.setBorder(new EmptyBorder(14, 22, 14, 22));
        button.putClientProperty(TextScale.MAX_FACTOR, 1.5); // its words are already large: more would not fit the card
        CheetahPeek cheetah = new CheetahPeek(DifficultyLook.color(difficulty));
        button.addActionListener(event -> {
            button.setEnabled(false);
            cheetah.leave(() -> { if (closed) show.run(); });
        });
        Messages.bind(ready, () -> {
            String text = Messages.get(READY.replace("{0}", player));
            write(ready, text);
            button.getAccessibleContext().setAccessibleDescription(text);
        });
        notice.putClientProperty("html.disable", true);      // it can start with a player's name

        JPanel buttonRow = UiKit.transparent(new FlowLayout(FlowLayout.CENTER, 0, 0));
        buttonRow.add(button);
        JPanel foot = UiKit.transparent(new BorderLayout(0, 14));
        foot.add(notice, BorderLayout.NORTH);
        foot.add(buttonRow, BorderLayout.CENTER);
        JPanel card = new DifficultyLook.Card(new BorderLayout(0, 14), difficulty);
        card.setBorder(new EmptyBorder(16, 30, 24, 30));
        card.add(ready, BorderLayout.NORTH);
        card.add(cheetah, BorderLayout.CENTER);
        card.add(foot, BorderLayout.SOUTH);
        JPanel level = UiKit.transparent(new FlowLayout(FlowLayout.CENTER, 0, 0));
        level.add(DifficultyLook.badge(difficulty.name(), difficulty));
        JPanel heading = UiKit.transparent(new BorderLayout(0, 4));
        heading.add(UiKit.title("?  QUESTION CHALLENGE", 24), BorderLayout.NORTH);
        heading.add(level, BorderLayout.SOUTH);
        page.add(heading, BorderLayout.NORTH);
        page.add(card, BorderLayout.CENTER);
    }

    /** One line in the middle, or two when the name is long: the name and then the question. */
    private static void write(JPanel lines, String text) {
        lines.removeAll();
        int comma = text.lastIndexOf(", ") + 1;
        JLabel all = line(text);
        if (all.getPreferredSize().width <= WIDTH || comma == 0) lines.add(all);
        else {
            lines.add(line(text.substring(0, comma)));
            lines.add(line(text.substring(comma + 1)));
        }
        TextScale.apply(lines);
    }

    private static JLabel line(String text) {
        JLabel line = UiKit.title("", 22);
        line.putClientProperty("html.disable", true);
        line.setText(text);
        line.setComponentOrientation(Messages.orientation());
        line.putClientProperty(TextScale.FIT_WIDTH, WIDTH);  // a long name in large text gets smaller
        return line;
    }

    boolean closed() { return closed; }

    /** The line for the question whether the player is still here. */
    JLabel notice() { return notice; }

    /** Puts the question back, in the language, colours and text size of this moment. */
    void open() {
        if (!closed) return;
        closed = false;
        page.removeAll();
        for (int i = 0; i < question.length; i++) {
            page.add(question[i], places[i]);
        }
        page.validate();                                     // the lists and texts need a size before they get a new look
        for (Component part : question) {
            Theme.refresh(part);
            TextScale.apply(part);
        }
        page.revalidate();
        page.repaint();
    }
}
