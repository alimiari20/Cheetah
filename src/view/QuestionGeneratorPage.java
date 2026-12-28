package view;

import static view.Theme.Tone.*;

import java.awt.*;
import java.io.IOException;
import java.util.*;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.text.DefaultCaret;
import model.Question;
import model.QuestionGenerator;
import model.QuestionGenerator.Suggestion;
import model.StudyTerm;

/** Study material on one side, one suggested question on the other: the administrator adds, changes or skips it. */
final class QuestionGeneratorPage extends MenuStyle.Page {
    private static final int REJECTED_SHOWN = 3;
    private final JTextArea material = UiKit.area("", 10);
    private final JTextArea notes = text(() -> "", 12, Font.PLAIN, MUTED, false);
    private final JPanel card = UiKit.transparent(new GridBagLayout());
    private final JLabel left = label("", 13, Font.BOLD, MUTED);
    private final JButton back, open, make, add, edit, skip;
    private final List<Suggestion> waiting = new ArrayList<>();
    private final Set<String> decided = new HashSet<>();
    private boolean opened;

    QuestionGeneratorPage(Runnable back, Runnable open, BiConsumer<String, Set<String>> make,
                          Consumer<Question> add, Consumer<Question> edit) {
        super(new BorderLayout(0, 12));
        this.back = MenuStyle.button("← CONTROL CENTER", false, back);
        this.open = MenuStyle.button("OPEN FILE", false, open);
        this.make = MenuStyle.button("MAKE QUESTIONS", true, () -> make.accept(material.getText(), Set.copyOf(decided)));
        this.add = MenuStyle.button("ADD", true, () -> add.accept(current()));
        this.edit = MenuStyle.button("EDIT", false, () -> edit.accept(current()));
        this.skip = MenuStyle.button("SKIP", false, () -> decide("All checked. Press MAKE QUESTIONS for more."));
        setBorder(new EmptyBorder(17, 28, 19, 28));
        JPanel heading = UiKit.transparent(new GridLayout(2, 1, 0, 4));
        heading.add(label("Question Generator", 26, Font.BOLD, TEXT));
        heading.add(label("New questions from study material. You decide which ones enter the bank.", 13, Font.PLAIN, MUTED));
        JPanel header = UiKit.transparent(new BorderLayout(12, 0));
        header.add(this.back, BorderLayout.LINE_START);
        header.add(heading, BorderLayout.CENTER);
        add(header, BorderLayout.NORTH);

        JPanel body = UiKit.transparent(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.fill = GridBagConstraints.BOTH;
        c.weighty = 1;
        c.weightx = .45;
        body.add(materialCard(), c);
        c.weightx = .55;
        c.insets = new Insets(0, 12, 0, 0);
        body.add(questionCard(), c);
        add(body, BorderLayout.CENTER);
        next("Press MAKE QUESTIONS. Nothing is saved before you press ADD.");
    }

    private static JLabel label(String text, int size, int style, Theme.Tone color) {
        JLabel label = MenuStyle.label(text, size, style, color);
        label.setBorder(new EmptyBorder(0, 4, 0, 4));
        return label;
    }

    private JPanel materialCard() {
        JPanel outer = MenuStyle.card(new BorderLayout(0, 10), 14);
        outer.setPreferredSize(new Dimension(0, 0));
        JPanel top = UiKit.transparent(new BorderLayout(0, 4));
        top.add(label("STUDY MATERIAL", 13, Font.BOLD, ACCENT), BorderLayout.NORTH);
        top.add(text(() -> Messages.get("One term in a line: term | meaning | topic"), 12, Font.PLAIN, MUTED, false), BorderLayout.CENTER);
        outer.add(top, BorderLayout.NORTH);
        // English comes first in a line, also when the game is in Hebrew.
        Messages.bind(material, () -> {
            material.setComponentOrientation(ComponentOrientation.LEFT_TO_RIGHT);
            material.getAccessibleContext().setAccessibleName(Messages.get("STUDY MATERIAL"));
        });
        JScrollPane scroll = new JScrollPane(material);
        Theme.lineBorder(scroll, null);
        outer.add(scroll, BorderLayout.CENTER);
        JPanel buttons = UiKit.transparent(new GridLayout(1, 2, 10, 0));
        buttons.add(open);
        buttons.add(make);
        JPanel bottom = UiKit.transparent(new BorderLayout(0, 8));
        bottom.add(notes, BorderLayout.CENTER);
        bottom.add(buttons, BorderLayout.SOUTH);
        outer.add(bottom, BorderLayout.SOUTH);
        return outer;
    }

    private JPanel questionCard() {
        JPanel outer = MenuStyle.card(new BorderLayout(0, 10), 14);
        outer.setPreferredSize(new Dimension(0, 0));
        JPanel top = UiKit.transparent(new BorderLayout(8, 0));
        top.add(label("SUGGESTED QUESTION", 13, Font.BOLD, ACCENT), BorderLayout.LINE_START);
        top.add(left, BorderLayout.LINE_END);
        outer.add(top, BorderLayout.NORTH);
        outer.add(FitWidthPanel.scroll(card), BorderLayout.CENTER);
        JPanel buttons = UiKit.transparent(new GridLayout(1, 3, 10, 0));
        buttons.add(skip);
        buttons.add(edit);
        buttons.add(add);
        outer.add(buttons, BorderLayout.SOUTH);
        return outer;
    }

    private Question current() { return waiting.get(0).question(); }

    /** Also after the editor: a question that was saved there is in the bank now and does not wait any more. */
    void open(List<Question> bank) {
        if (!opened) loadBundled();
        int before = waiting.size();
        waiting.removeIf(suggestion -> bank.stream().anyMatch(question -> question.id().equals(suggestion.question().id()))
                && decided.add(suggestion.question().text()));
        if (waiting.size() < before) next("The question was added to the bank.");
    }

    /** Only now: during a game no hidden page may hold words that answer its questions. */
    private void loadBundled() {
        opened = true;
        try {
            setMaterial(StudyTerm.bundled());
        } catch (IOException missing) {
            Messages.bind(notes, () -> notes.setText(Messages.get(missing.getMessage())));
        }
    }

    void setMaterial(String text) {
        material.setText(text);
        material.setCaretPosition(0);
        Messages.bind(notes, () -> notes.setText(""));
    }

    void busy(boolean busy) {
        for (JComponent part : List.of(back, open, make, material)) part.setEnabled(!busy);
        for (JComponent part : List.of(add, edit, skip)) part.setEnabled(!busy && !waiting.isEmpty());
        if (busy) Messages.set(left, "Working…");
        else count();
    }

    void show(StudyTerm.Material read, QuestionGenerator.Result result) {
        Messages.bind(notes, () -> notes.setText(notes(read.rejected(), result.textOnly())));
        waiting.clear();
        waiting.addAll(result.suggestions());
        String nothing = decided.isEmpty() ? "No questions can be made. At least four different terms are needed."
                : "No more new questions from this material. Add terms, or press MAKE QUESTIONS to see the skipped ones again.";
        if (waiting.isEmpty()) decided.clear();
        next(nothing);
    }

    private static String notes(List<StudyTerm.Rejected> rejected, boolean textOnly) {
        var lines = new ArrayList<String>();
        if (textOnly) lines.add(Messages.get("The AI is not available on this computer, so only words were compared. Check the wrong answers with care."));
        if (!rejected.isEmpty()) lines.add(Messages.get("Lines that were not used") + ": " + rejected.size());
        rejected.stream().limit(REJECTED_SHOWN).forEach(line ->
                lines.add(Messages.get("Line") + " " + line.line() + ": " + Messages.get(line.reason())));
        return String.join("\n", lines);
    }

    private void decide(String whenLast) {
        decided.add(waiting.remove(0).question().text());
        next(whenLast);
    }

    private void next(String whenEmpty) {
        if (waiting.isEmpty()) message(whenEmpty, SUCCESS);
        else showQuestion(waiting.get(0));
        count();
        for (JButton button : List.of(add, edit, skip)) button.setEnabled(!waiting.isEmpty());
    }

    private void count() {
        Messages.bind(left, () -> left.setText(waiting.isEmpty() ? "" : Messages.get("Left to check") + ": " + waiting.size()));
    }

    private void message(String text, Theme.Tone color) {
        card.removeAll();
        line(text(() -> Messages.get(text), 14, Font.BOLD, color, false), 0);
        finish();
    }

    /** Everything that would enter the bank, in both languages, and the line of the material it was made from. */
    private void showQuestion(Suggestion suggestion) {
        Question question = suggestion.question();
        boolean both = question.hebrew() != null;
        card.removeAll();
        line(text(() -> Messages.get(question.difficulty().name()) + "   •   " + question.category(), 12, Font.BOLD, MUTED, false), 6);
        line(text(question::text, 15, Font.BOLD, TEXT, false), 2);
        if (both) line(text(() -> question.prompt(true), 14, Font.BOLD, TEXT, true), 8);
        for (int i = 0; i < question.choices().size(); i++) {
            boolean right = i == question.correctIndex();
            String mark = (right ? "✓ " : "") + (char) ('A' + i) + ". ", english = question.choices().get(i);
            line(text(() -> mark + english, 13, right ? Font.BOLD : Font.PLAIN, right ? SUCCESS : TEXT, false), 0);
            String hebrew = both ? question.answers(true).get(i) : "";
            if (both) line(text(() -> hebrew, 12, Font.PLAIN, right ? SUCCESS : MUTED, true), 6);
        }
        line(text(() -> Messages.get("From the material") + ":", 12, Font.BOLD, ACCENT, false), 0);
        line(text(suggestion.source()::source, 12, Font.PLAIN, MUTED, false), 0);
        finish();
    }

    private void line(JTextArea text, int gap) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(0, 0, gap + 2, 6);
        card.add(text, c);
    }

    private void finish() {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.weighty = 1;
        card.add(UiKit.transparent(), c);
        Messages.refresh(card);
        card.revalidate();
        card.repaint();
        card.scrollRectToVisible(new Rectangle(0, 0, 1, 1));
    }

    /** Text that wraps and reads in its own direction, whatever the language of the game is. */
    private static JTextArea text(Supplier<String> source, int size, int style, Theme.Tone color, boolean hebrew) {
        JTextArea area = new JTextArea();
        ((DefaultCaret) area.getCaret()).setUpdatePolicy(DefaultCaret.NEVER_UPDATE);
        area.setEditable(false);
        area.setFocusable(false);
        area.setOpaque(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setBorder(new EmptyBorder(0, 4, 0, hebrew ? 12 : 4));           // the first Hebrew letter reaches past its measured width
        area.setFont(Theme.font(size, style));
        Theme.foreground(area, color);
        Messages.bind(area, () -> {
            area.setText(source.get());
            boolean rightToLeft = hebrew || area.getText().codePoints().filter(Character::isLetter).findFirst().stream()
                    .anyMatch(letter -> Character.UnicodeBlock.of(letter) == Character.UnicodeBlock.HEBREW);
            area.setComponentOrientation(rightToLeft ? ComponentOrientation.RIGHT_TO_LEFT : ComponentOrientation.LEFT_TO_RIGHT);
        });
        return area;
    }
}
