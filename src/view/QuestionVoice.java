package view;

import static view.Theme.Tone.*;

import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import model.Question;

/**
 * Reads the question of a {@link QuestionDialog} aloud and frames the answer that is being read.
 * It never tells which answer is right before the player has answered.
 */
final class QuestionVoice {
    static final String NO_HEBREW_VOICE = "This computer has no Hebrew voice, so the question is read in English.";
    static final String FAILED = "The question could not be read aloud on this computer.";
    private static final Border PLAIN = new EmptyBorder(9, 10, 9, 10);

    private final SpeechReader reader = SpeechReader.shared();
    private final Question question;
    private final JRadioButton[] answers;
    private final Runnable layoutChanged;
    private final JButton button = Theme.button("READ", false);
    private final JLabel note = UiKit.sub("");
    private boolean used, reading, closed;

    QuestionVoice(Question question, JRadioButton[] answers, Runnable layoutChanged) {
        this.question = question;
        this.answers = answers;
        this.layoutChanged = layoutChanged;
        button.setIcon(new SpeakerIcon());
        button.setFocusable(false);                                      // the keyboard has S, and Enter stays with the answer
        Messages.bind(button, () -> {
            button.setText(Messages.get(reading ? "STOP" : "READ"));
            button.setToolTipText(Messages.get("Read the question aloud (S)"));
        });
        button.addActionListener(event -> toggle());
        button.setVisible(reader.available());
        note.setVisible(false);
    }

    JButton button() { return button; }
    JLabel note() { return note; }

    /** Room as wide as the button at the other side, so that the lines between them stay in the middle; none for big text. */
    Component balance() {
        return new Box.Filler(new Dimension(), new Dimension(), new Dimension()) {
            @Override public Dimension getPreferredSize() {
                boolean room = button.isVisible() && Accessibility.size(Accessibility.Size.TEXT_SIZE) <= 125;
                return new Dimension(room ? button.getPreferredSize().width : 0, 0);
            }
        };
    }
    boolean speaking() { return reading; }

    /** Adds the S key and, when the player asked for it in the ♿ panel, starts to read. */
    void open(JComponent page) {
        page.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_S, 0), "read");
        page.getActionMap().put("read", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { if (button.isVisible()) toggle(); }
        });
        reader.prepare(() -> { if (!closed && !reader.available()) button.setVisible(false); });
        if (Accessibility.on(Accessibility.Option.READ_ALOUD)) readQuestion();
    }

    /** The player has answered: says how it went and why, but only to a player who listens. */
    void answered(boolean correct) {
        boolean listens = used || Accessibility.on(Accessibility.Option.READ_ALOUD);
        reader.stop();
        if (listens) readResult(correct);
        result = correct;
    }

    /** The computer answers instead of the player: silence, and nothing to press. */
    void computerAnswers() {
        closed = true;
        reader.stop();
        button.setVisible(false);
    }

    void close() {
        closed = true;
        reader.stop();
    }

    private Boolean result;                                               // null until the player has answered

    private void toggle() {
        if (closed) return;
        used = true;
        if (reading) reader.stop();
        else if (result != null) readResult(result);
        else readQuestion();
    }

    private void readQuestion() { read(questionTexts(false), questionTexts(true), true); }

    private void readResult(boolean correct) {
        read(List.of(correct ? "Correct." : "Incorrect.", question.explanation()),
                question.hebrew() == null ? null
                        : List.of(correct ? "תשובה נכונה." : "תשובה לא נכונה.", question.rationale(true)), false);
    }

    private List<String> questionTexts(boolean hebrew) {
        if (hebrew && question.hebrew() == null) return null;
        var texts = new ArrayList<String>();
        texts.add(question.prompt(hebrew));
        for (int i = 0; i < answers.length; i++)
            texts.add((hebrew ? "תשובה " + (char) ('א' + i) : "Answer " + (char) ('A' + i)) + ": " + question.answers(hebrew).get(i));
        return texts;
    }

    private void read(List<String> english, List<String> hebrew, boolean withAnswers) {
        if (!reader.available()) return;
        say("");
        reader.read(english, Messages.isHebrew() ? hebrew : null, new SpeechReader.Listener() {
            @Override public void part(int index) { frame(withAnswers ? index - 1 : -1); }
            @Override public void englishInstead() { say(NO_HEBREW_VOICE); }
            @Override public void failed() { say(FAILED); }
            @Override public void finished() {
                frame(-1);
                show(false);
            }
        });
        show(true);
    }

    private void show(boolean on) {
        reading = on;
        Messages.refresh(button);
    }

    private void frame(int answer) {
        for (int i = 0; i < answers.length; i++) {
            answers[i].setBorderPainted(i == answer);                    // off by default for a radio button
            answers[i].setBorder(i != answer ? PLAIN : BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(ACCENT.color(), 3), new EmptyBorder(6, 7, 6, 7)));
        }
        // With big text the answers scroll: the one being read must be on the screen.
        if (answer >= 0) answers[answer].scrollRectToVisible(new Rectangle(answers[answer].getSize()));
    }

    private void say(String text) {
        boolean shown = note.isVisible();
        Messages.set(note, text);
        note.setVisible(!text.isEmpty());
        if (shown != note.isVisible() && !closed) layoutChanged.run();
    }

    /** A loudspeaker with two sound waves. */
    private static final class SpeakerIcon implements Icon {
        @Override public int getIconWidth() { return 20; }
        @Override public int getIconHeight() { return 16; }
        @Override public void paintIcon(Component c, Graphics graphics, int x, int y) {
            Graphics2D g = MenuStyle.smooth(graphics);
            g.translate(x, y);
            g.setColor(c.getForeground());
            g.fillPolygon(new int[] {0, 4, 9, 9, 4, 0}, new int[] {5, 5, 1, 15, 11, 11}, 6);
            g.setStroke(new BasicStroke(2, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.drawArc(8, 4, 6, 8, -60, 120);
            g.drawArc(8, 1, 11, 14, -60, 120);
            g.dispose();
        }
    }
}
