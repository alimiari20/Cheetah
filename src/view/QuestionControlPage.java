package view;

import static view.Theme.Tone.*;

import java.awt.*;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import model.Difficulty;
import model.Question;
import model.QuestionHealth;
import model.QuestionHealth.Kind;
import model.QuestionHealth.Problem;
import model.QuestionHealth.Topic;

/** The state of the whole question bank: one score, a map of topics and levels, and the problems with their solution. */
final class QuestionControlPage extends MenuStyle.Page {
    private static final int ONE_LINE = 34, LONGEST = 76;              // letters that fit in the smallest window
    private final BiConsumer<Topic, Difficulty> add;
    private final Consumer<Question> open;
    private final JLabel score = label("", 34, Font.BOLD, TEXT);
    private final JLabel summary = label("", 13, Font.PLAIN, MUTED);
    private final Meter meter = new Meter();
    private final Cell[][] cells = new Cell[Topic.values().length][Difficulty.questionLevels().size()];
    private final JLabel listTitle = label("PROBLEMS", 13, Font.BOLD, ACCENT);
    private final JButton showProblems = MenuStyle.button("ALL PROBLEMS", false, this::listProblems);
    private final JPanel rows = UiKit.transparent(new GridBagLayout());
    private QuestionHealth health = QuestionHealth.of(List.of());

    QuestionControlPage(Runnable back, BiConsumer<Topic, Difficulty> add, Consumer<Question> open, Runnable generate) {
        super(new BorderLayout(0, 12));
        this.add = add;
        this.open = open;
        setBorder(new EmptyBorder(17, 28, 19, 28));
        JPanel heading = UiKit.transparent(new GridLayout(2, 1, 0, 4));
        heading.add(label("Question Control Center", 26, Font.BOLD, TEXT));
        heading.add(label("See what the question bank is missing and fix it", 13, Font.PLAIN, MUTED));
        JPanel header = UiKit.transparent(new BorderLayout(12, 0));
        header.add(MenuStyle.button("← DASHBOARD", false, back), BorderLayout.LINE_START);
        header.add(heading, BorderLayout.CENTER);
        header.add(MenuStyle.button("GENERATE QUESTIONS", true, generate), BorderLayout.LINE_END);
        JPanel top = UiKit.transparent(new BorderLayout(0, 12));
        top.add(header, BorderLayout.NORTH);
        top.add(healthCard(), BorderLayout.CENTER);
        add(top, BorderLayout.NORTH);

        JPanel body = UiKit.transparent(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.fill = GridBagConstraints.BOTH;
        c.weighty = 1;
        c.weightx = .5;
        body.add(mapCard(), c);
        c.insets = new Insets(0, 12, 0, 0);
        body.add(listCard(), c);
        add(body, BorderLayout.CENTER);
        show(List.of());
    }

    /** With a little room at both sides: the first Hebrew letter reaches past the measured width and would be cut. */
    private static JLabel label(String text, int size, int style, Theme.Tone color) {
        JLabel label = MenuStyle.label(text, size, style, color);
        label.setBorder(new EmptyBorder(0, 4, 0, 4));
        return label;
    }

    private JPanel healthCard() {
        JPanel card = MenuStyle.card(new BorderLayout(18, 6), 14);
        card.add(score, BorderLayout.LINE_START);
        JPanel right = UiKit.transparent(new BorderLayout(0, 6));
        right.add(label("BANK HEALTH", 13, Font.BOLD, ACCENT), BorderLayout.NORTH);
        right.add(meter, BorderLayout.CENTER);
        right.add(summary, BorderLayout.SOUTH);
        card.add(right, BorderLayout.CENTER);
        return card;
    }

    private JPanel mapCard() {
        JPanel card = MenuStyle.card(new BorderLayout(0, 10), 14);
        card.setPreferredSize(new Dimension(0, 0));                      // both cards share the width evenly
        card.add(label("TOPICS AND LEVELS", 13, Font.BOLD, ACCENT), BorderLayout.NORTH);
        JPanel grid = UiKit.transparent(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.fill = GridBagConstraints.BOTH;
        c.insets = new Insets(3, 3, 3, 3);
        for (Difficulty level : Difficulty.questionLevels()) {
            c.gridx = level.ordinal() + 1;
            c.weightx = .2;
            JLabel title = label(level.name(), 12, Font.BOLD, MUTED);
            title.setHorizontalAlignment(SwingConstants.CENTER);
            grid.add(title, c);
        }
        for (Topic topic : Topic.values()) {
            c.gridy = topic.ordinal() + 1;
            c.gridx = 0;
            c.weightx = .4;
            c.weighty = 1;
            grid.add(label(topic.label(), 13, Font.BOLD, TEXT), c);
            c.weightx = .2;
            for (Difficulty level : Difficulty.questionLevels()) {
                c.gridx = level.ordinal() + 1;
                Cell cell = new Cell(topic, level);
                cells[topic.ordinal()][level.ordinal()] = cell;
                grid.add(cell, c);
            }
        }
        card.add(grid, BorderLayout.CENTER);
        JPanel legend = UiKit.transparent(new FlowLayout(FlowLayout.CENTER, 14, 0));
        for (State state : State.values()) legend.add(label(state.legend, 12, Font.BOLD, state.color));
        card.add(legend, BorderLayout.SOUTH);
        return card;
    }

    private JPanel listCard() {
        JPanel card = MenuStyle.card(new BorderLayout(0, 10), 14);
        card.setPreferredSize(new Dimension(0, 0));
        JPanel title = UiKit.transparent(new BorderLayout(8, 0));
        title.add(listTitle, BorderLayout.CENTER);
        title.add(showProblems, BorderLayout.LINE_END);
        card.add(title, BorderLayout.NORTH);
        card.add(FitWidthPanel.scroll(rows), BorderLayout.CENTER);
        return card;
    }

    void show(List<Question> questions) {
        health = QuestionHealth.of(questions);
        Messages.bind(score, () -> score.setText("\u200E" + health.score() + " / 100"));
        Messages.bind(summary, () -> summary.setText(Messages.get("Questions") + ": " + health.total()
                + "   •   " + Messages.get("Gaps") + ": " + health.gaps()
                + "   •   " + Messages.get("Questions to fix") + ": " + health.questionsToFix()));
        meter.repaint();
        for (Cell[] line : cells) for (Cell cell : line) cell.update();
        listProblems();
    }

    private void listProblems() {
        Messages.set(listTitle, "PROBLEMS");
        showProblems.setVisible(false);
        rows.removeAll();
        for (Problem problem : health.problems()) {
            Question question = problem.question();
            if (question == null) {
                addRow(problem.kind() == Kind.MISSING ? State.MISSING : State.SINGLE, title(problem.kind()),
                        () -> place(problem.topic(), problem.difficulty()),
                        "ADD", () -> add.accept(problem.topic(), problem.difficulty()));
            } else {
                addRow(State.SINGLE, title(problem.kind()), () -> question.prompt(Messages.isHebrew()),
                        "FIX", () -> open.accept(question));
            }
        }
        finishRows("No problems: every topic and level is covered.");
    }

    private void listCell(Topic topic, Difficulty level) {
        Messages.bind(listTitle, () -> listTitle.setText(place(topic, level)));
        showProblems.setVisible(true);
        rows.removeAll();
        for (Question question : health.questions(topic, level)) {
            boolean broken = health.problems().stream().anyMatch(problem -> question.equals(problem.question()));
            addRow(broken ? State.SINGLE : State.GOOD, question.category(),
                    () -> question.prompt(Messages.isHebrew()), "OPEN", () -> open.accept(question));
        }
        if (health.questions(topic, level).size() < QuestionHealth.ENOUGH)
            addRow(State.MISSING, "Another question is needed here", () -> place(topic, level),
                    "ADD", () -> add.accept(topic, level));
        finishRows("");
    }

    private static String title(Kind kind) {
        return switch (kind) {
            case MISSING -> "No questions here";
            case SINGLE -> "Only one question";
            case GIVEAWAY -> "The right answer is far longer";
            case UNKNOWN_TOPIC -> "Not a course topic";
            case NO_HEBREW -> "No Hebrew translation";
        };
    }

    private static String place(Topic topic, Difficulty level) {
        return Messages.get(topic.label()) + "   •   " + Messages.get(level.name());
    }

    private void addRow(State state, String title, java.util.function.Supplier<String> detail, String action, Runnable run) {
        JPanel row = UiKit.transparent(new BorderLayout(10, 0));
        JLabel mark = label(state.mark, 17, Font.BOLD, state.color);
        mark.setPreferredSize(new Dimension(24, 24));
        row.add(mark, BorderLayout.LINE_START);
        JPanel text = UiKit.transparent(new BorderLayout(0, 2));
        text.add(label(title, 13, Font.BOLD, TEXT), BorderLayout.NORTH);
        text.add(detail(detail), BorderLayout.CENTER);
        row.add(text, BorderLayout.CENTER);
        JButton button = MenuStyle.button(action, false, run);
        Messages.bind(button, () -> {
            button.setText(Messages.get(action));
            button.getAccessibleContext().setAccessibleDescription(Messages.get(title) + ". " + detail.get());
        });
        row.add(button, BorderLayout.LINE_END);
        addLine(row, 0);
    }

    /** One line for a place on the map, two lines for a question; the whole question is in the tooltip. */
    private static JTextArea detail(java.util.function.Supplier<String> source) {
        JTextArea area = new JTextArea();
        area.setEditable(false);
        // Otherwise the caret of every new text scrolls the list down to it.
        ((javax.swing.text.DefaultCaret) area.getCaret()).setUpdatePolicy(javax.swing.text.DefaultCaret.NEVER_UPDATE);
        area.setFocusable(false);
        area.setOpaque(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setBorder(new EmptyBorder(0, 4, 0, 4));
        area.setFont(Theme.font(12, Font.PLAIN));
        Theme.foreground(area, MUTED);
        Messages.bind(area, () -> {
            String full = source.get().replaceAll("\\s+", " ");
            area.setText(full.length() > LONGEST ? full.substring(0, LONGEST - 1) + "…" : full);
            area.setRows(full.length() > ONE_LINE ? 2 : 1);
            area.setToolTipText(full);
        });
        return area;
    }

    private void addLine(JComponent line, double weight) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.weightx = 1;
        c.weighty = weight;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(0, 0, 9, 6);
        rows.add(line, c);
    }

    private void finishRows(String whenEmpty) {
        if (rows.getComponentCount() == 0) addLine(label(whenEmpty, 13, Font.BOLD, SUCCESS), 0);
        addLine(UiKit.transparent(), 1);                                 // keeps the rows at the top
        Messages.refresh(rows);
        rows.revalidate();
        rows.repaint();
        rows.scrollRectToVisible(new Rectangle(0, 0, 1, 1));
    }

    /** Every state has its own sign, so that it can be read without its colour. */
    private enum State {
        GOOD("✓", "✓ Two or more", SUCCESS), SINGLE("!", "! Only one", ACCENT), MISSING("✖", "✖ None", DANGER);

        final String mark, legend;
        final Theme.Tone color;

        State(String mark, String legend, Theme.Tone color) {
            this.mark = mark;
            this.legend = legend;
            this.color = color;
        }

        static State of(int questions) {
            return questions == 0 ? MISSING : questions < QuestionHealth.ENOUGH ? SINGLE : GOOD;
        }
    }

    /** One topic and level on the map; a press lists its questions. */
    private final class Cell extends JButton {
        private final Topic topic;
        private final Difficulty level;

        Cell(Topic topic, Difficulty level) {
            this.topic = topic;
            this.level = level;
            setFont(Theme.font(15, Font.BOLD));
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setPreferredSize(new Dimension(62, 36));
            addActionListener(event -> listCell(topic, level));
        }

        void update() {
            Messages.bind(this, () -> {
                int count = health.questions(topic, level).size();
                setText("\u200E" + State.of(count).mark + " " + count);
                getAccessibleContext().setAccessibleName(place(topic, level) + ": " + count);
                setToolTipText(place(topic, level) + ": " + count);
            });
            repaint();
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = MenuStyle.smooth(graphics);
            Theme.Tone tone = State.of(health.questions(topic, level).size()).color;
            boolean active = getModel().isRollover() || isFocusOwner();
            UiKit.frame(g, 0, 0, getWidth(), getHeight(), 12, active ? 4 : 2, tone.color(),
                    (active ? SECONDARY : BACKGROUND).color());
            g.setFont(getFont());
            g.setColor(tone.color());
            FontMetrics metrics = g.getFontMetrics();
            g.drawString(getText(), (getWidth() - metrics.stringWidth(getText())) / 2,
                    (getHeight() - metrics.getHeight()) / 2 + metrics.getAscent());
            g.dispose();
        }
    }

    /** The score as a bar that fills from the reading side. */
    private final class Meter extends JComponent {
        Meter() { setPreferredSize(new Dimension(200, 16)); }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = MenuStyle.smooth(graphics);
            int height = Math.min(16, getHeight()), y = (getHeight() - height) / 2;
            int filled = getWidth() * health.score() / 100;
            g.setColor(BACKGROUND.color());
            g.fillRoundRect(0, y, getWidth(), height, height, height);
            g.setColor((health.score() >= 80 ? SUCCESS : health.score() >= 50 ? ACCENT : DANGER).color());
            g.fillRoundRect(getComponentOrientation().isLeftToRight() ? 0 : getWidth() - filled, y, filled, height, height, height);
            g.dispose();
        }
    }
}
