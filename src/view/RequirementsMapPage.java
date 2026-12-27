package view;

import static view.Theme.Tone.*;

import java.awt.*;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import model.RequirementsMap;
import model.RequirementsMap.Check;
import model.RequirementsMap.Requirement;
import model.RequirementsMap.State;

/** The SRS as a map: a press on a requirement shows the tests that check it and their results in the last run. */
final class RequirementsMapPage extends MenuStyle.Page {
    private static final int IN_A_LINE = 10;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.ROOT);
    private static final String[][] CHAPTERS = {
        {"3.2.1", "Game setup"}, {"3.2.2", "Board"}, {"3.2.3", "Dice and turns"}, {"3.2.4", "Moves and captures"},
        {"3.2.5", "Questions"}, {"3.2.6", "Surprises"}, {"3.2.7", "End of the game"}, {"3.2.8", "Game history"},
        {"3.2.9", "Administration"}, {"3.3", "Performance"}, {"3.4", "Design and delivery"}};

    private final JLabel score = label("", 34, Font.BOLD, TEXT);
    private final JLabel summary = label("", 13, Font.PLAIN, MUTED);
    private final JLabel warning = label("The code changed after this run. Run the tests again.", 13, Font.BOLD, DANGER);
    private final Meter meter = new Meter();
    private final JPanel map = UiKit.transparent(new GridBagLayout());
    private final JPanel states = UiKit.transparent(new GridLayout(1, 0, 6, 0));
    private final JTextField search = new JTextField();
    private final JLabel listTitle = label("", 13, Font.BOLD, ACCENT);
    private final JButton attention = MenuStyle.button("WHAT NEEDS ATTENTION", false, this::listAttention);
    private final JPanel rows = UiKit.transparent(new GridBagLayout());
    private RequirementsMap data;
    private String selected;

    RequirementsMapPage(Runnable back, Runnable refresh) {
        super(new BorderLayout(0, 12));
        setBorder(new EmptyBorder(17, 28, 19, 28));
        JPanel heading = UiKit.transparent(new GridLayout(2, 1, 0, 4));
        heading.add(label("Requirements Map", 26, Font.BOLD, TEXT));
        heading.add(label("Press a requirement to see which tests check it and whether they passed", 13, Font.PLAIN, MUTED));
        JPanel header = UiKit.transparent(new BorderLayout(12, 0));
        header.add(MenuStyle.button("← DASHBOARD", false, back), BorderLayout.LINE_START);
        header.add(heading, BorderLayout.CENTER);
        header.add(MenuStyle.button("REFRESH RESULTS", false, refresh), BorderLayout.LINE_END);
        JPanel top = UiKit.transparent(new BorderLayout(0, 12));
        top.add(header, BorderLayout.NORTH);
        top.add(runCard(), BorderLayout.CENTER);
        add(top, BorderLayout.NORTH);

        JPanel body = UiKit.transparent(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.fill = GridBagConstraints.BOTH;
        c.weighty = 1;
        c.weightx = .57;                                                 // room for the names of the chapters in a wide font
        body.add(mapCard(), c);
        c.weightx = .43;
        c.insets = new Insets(0, 12, 0, 0);
        body.add(listCard(), c);
        add(body, BorderLayout.CENTER);
    }

    /** With a little room at both sides: the first Hebrew letter reaches past the measured width and would be cut. */
    private static JLabel label(String text, int size, int style, Theme.Tone color) {
        JLabel label = MenuStyle.label(text, size, style, color);
        label.setBorder(new EmptyBorder(0, 4, 0, 4));
        return label;
    }

    private JPanel runCard() {
        JPanel card = MenuStyle.card(new BorderLayout(18, 6), 14);
        card.add(score, BorderLayout.LINE_START);
        JPanel right = UiKit.transparent(new BorderLayout(0, 6));
        right.add(label("REQUIREMENTS WITH A TEST", 13, Font.BOLD, ACCENT), BorderLayout.NORTH);
        right.add(meter, BorderLayout.CENTER);
        JPanel lines = UiKit.transparent(new BorderLayout(0, 3));
        lines.add(summary, BorderLayout.NORTH);
        lines.add(warning, BorderLayout.SOUTH);
        right.add(lines, BorderLayout.SOUTH);
        card.add(right, BorderLayout.CENTER);
        return card;
    }

    private JPanel mapCard() {
        JPanel card = MenuStyle.card(new BorderLayout(0, 10), 14);
        card.setPreferredSize(new Dimension(0, 0));                      // the two cards share the width
        card.add(label("ALL THE REQUIREMENTS OF THE SRS", 13, Font.BOLD, ACCENT), BorderLayout.NORTH);
        card.add(FitWidthPanel.scroll(map), BorderLayout.CENTER);
        card.add(states, BorderLayout.SOUTH);
        return card;
    }

    private JPanel listCard() {
        JPanel card = MenuStyle.card(new BorderLayout(0, 10), 14);
        card.setPreferredSize(new Dimension(0, 0));
        JLabel caption = label("SEARCH A NUMBER, A WORD OR A TEST", 13, Font.BOLD, ACCENT);
        caption.setLabelFor(search);
        MenuStyle.field(search);
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { listSearch(); }
            @Override public void removeUpdate(DocumentEvent event) { listSearch(); }
            @Override public void changedUpdate(DocumentEvent event) { listSearch(); }
        });
        JPanel title = UiKit.transparent(new BorderLayout(8, 0));
        title.add(listTitle, BorderLayout.CENTER);
        title.add(attention, BorderLayout.LINE_END);
        JPanel top = UiKit.transparent(new BorderLayout(0, 6));
        top.add(caption, BorderLayout.NORTH);
        top.add(search, BorderLayout.CENTER);
        top.add(title, BorderLayout.SOUTH);
        card.add(top, BorderLayout.NORTH);
        card.add(FitWidthPanel.scroll(rows), BorderLayout.CENTER);
        return card;
    }

    /** Shows a new reading of the results; a requirement that was open stays open. */
    void show(RequirementsMap fresh) {
        data = fresh;
        var run = data.run();
        String when = TIME.format(run.finished().atZone(ZoneId.systemDefault()));
        score.setText("\u200E" + data.tested() + " / " + data.requirements().size());
        Messages.bind(summary, () -> summary.setText(Messages.get("Last test run") + ": \u200E" + when + "\u200E   •   "
                + Messages.get("Checks") + ": " + run.runs() + "   •   " + Messages.get("Failed") + ": " + run.failed()
                + "   •   \u200E" + run.system() + "\u200E"));
        warning.setVisible(data.codeChanged());
        meter.repaint();
        drawMap();
        states.removeAll();
        for (State state : List.of(State.PASSED, State.REVIEW, State.NOT_RUN, State.NO_TEST, State.FAILED)) states.add(new Filter(state));
        Messages.refresh(states);
        var open = data.requirements().stream().filter(requirement -> requirement.id().equals(selected)).findFirst();
        if (open.isPresent()) open(open.get()); else listAttention();
        revalidate();
        repaint();
    }

    private void drawMap() {
        map.removeAll();
        GridBagConstraints c = new GridBagConstraints();
        c.fill = GridBagConstraints.BOTH;
        for (String[] chapter : CHAPTERS) {
            c.gridy++;
            c.gridx = 0;
            c.weightx = 0;
            c.insets = new Insets(2, 0, 6, 6);
            JPanel name = UiKit.transparent(new GridLayout(2, 1));
            name.add(label(chapter[1], 12, Font.BOLD, TEXT));
            name.add(label("\u200E" + chapter[0], 11, Font.PLAIN, MUTED));
            JPanel atTheTop = UiKit.transparent(new BorderLayout());
            atTheTop.add(name, BorderLayout.NORTH);
            map.add(atTheTop, c);
            JPanel cells = UiKit.transparent(new GridLayout(0, IN_A_LINE, 4, 4));
            var inside = data.requirements().stream().filter(r -> r.chapter().equals(chapter[0])).toList();
            for (Requirement requirement : inside) cells.add(new Cell(requirement));
            for (int i = inside.size(); i < IN_A_LINE; i++) cells.add(UiKit.transparent());
            cells.setMinimumSize(cells.getPreferredSize());               // never flatter, also in the smallest window
            c.gridx = 1;
            c.weightx = 1;
            map.add(cells, c);
        }
        c.gridy++;
        c.weighty = 1;
        map.add(UiKit.transparent(), c);                                 // keeps the chapters at the top
        Messages.refresh(map);
    }

    private void listAttention() { showList("WHAT NEEDS ATTENTION", data.attention(), "Every requirement passed its tests."); }

    private void listSearch() {
        if (data == null) return;
        if (search.getText().isBlank()) listAttention();
        else showList("SEARCH RESULTS", data.search(search.getText()), "Nothing was found.");
    }

    private void showList(String title, List<Requirement> requirements, String whenEmpty) {
        selected = null;
        Messages.bind(listTitle, () -> listTitle.setText(Messages.get(title) + ": " + requirements.size()));
        attention.setVisible(!title.equals("WHAT NEEDS ATTENTION"));
        rows.removeAll();
        for (Requirement requirement : requirements) {
            JPanel row = row(requirement.state(), () -> "\u200E" + requirement.id(), () -> english(requirement.text()), true);
            JButton open = MenuStyle.button("OPEN", false, () -> open(requirement));
            Messages.bind(open, () -> {
                open.setText(Messages.get("OPEN"));
                open.getAccessibleContext().setAccessibleDescription(requirement.id());
            });
            row.add(open, BorderLayout.LINE_END);
            addLine(row, 0);
        }
        if (requirements.isEmpty()) addLine(label(whenEmpty, 13, Font.BOLD, MUTED), 0);
        finishRows();
    }

    private void open(Requirement requirement) {
        selected = requirement.id();
        Messages.bind(listTitle, () -> listTitle.setText("\u200E" + requirement.id() + "\u200E   •   "
                + Messages.get(Look.of(requirement.state()).name)));
        attention.setVisible(true);
        rows.removeAll();
        JTextArea quote = text(() -> english(requirement.text()), 14, TEXT, 0);
        addLine(quote, 0);
        if (requirement.textChanged())
            addLine(text(() -> Messages.get("The text of this requirement changed after its tests were chosen. Check them again."),
                    13, SURPRISE, 0), 0);
        if (!requirement.note().isEmpty()) addLine(text(() -> Messages.get(requirement.note()), 13, SURPRISE, 0), 0);
        if (!requirement.checks().isEmpty()) addLine(label("TESTS OF THIS REQUIREMENT", 13, Font.BOLD, ACCENT), 0);
        for (Check check : requirement.checks())
            addLine(row(check.state(), () -> words(check.name()), () -> details(check, requirement.id()), false), 0);
        finishRows();
    }

    /** The SRS is written in English: its full stops stay at the end of the line in the Hebrew window too. */
    private static String english(String text) { return "\u200E" + text + "\u200E"; }

    /** "Class.theMethodName" with places to break a line between its words. */
    private static String words(String test) { return "\u200E" + test.replaceAll("(?<=[a-z.])(?=[A-Z])", "\u200B"); }

    private String details(Check check, String here) {
        List<String> parts = new ArrayList<>();
        if (check.result() == null) parts.add(Messages.get("This test was not part of the last run."));
        else {
            parts.add(Messages.get("Checks") + ": " + check.result().runs());
            if (check.result().failed() > 0) parts.add(Messages.get("Failed") + ": " + check.result().failed());
            parts.add(Messages.get("Seconds") + ": " + String.format(Locale.ROOT, "%.2f", check.result().seconds()));
        }
        var others = data.checkedBy(check.name()).stream().filter(id -> !id.equals(here)).toList();
        if (!others.isEmpty()) parts.add(Messages.get("Also checks") + ": \u200E" + String.join(", ", others) + "\u200E");
        return String.join("   •   ", parts);
    }

    private static JPanel row(State state, Supplier<String> title, Supplier<String> detail, boolean brief) {
        Look look = Look.of(state);
        JPanel row = UiKit.transparent(new BorderLayout(10, 0));
        JLabel mark = label(look.mark, 17, Font.BOLD, look.color);
        mark.setPreferredSize(new Dimension(28, 24));
        mark.setVerticalAlignment(SwingConstants.TOP);
        mark.getAccessibleContext().setAccessibleName(look.name);
        row.add(mark, BorderLayout.LINE_START);
        JPanel text = UiKit.transparent(new BorderLayout(0, 2));
        JTextArea first = text(title, 13, TEXT, 0);
        first.setFont(Theme.font(13, Font.BOLD));
        text.add(first, BorderLayout.NORTH);
        text.add(text(detail, 12, MUTED, brief ? 88 : 0), BorderLayout.CENTER);
        row.add(text, BorderLayout.CENTER);
        return row;
    }

    /** Text that takes as many lines as it needs; with a limit, the rest is in the tooltip. */
    private static JTextArea text(Supplier<String> source, int size, Theme.Tone color, int limit) {
        JTextArea area = new JTextArea();
        area.setEditable(false);
        // Otherwise the caret of every new text scrolls the list down to it.
        ((javax.swing.text.DefaultCaret) area.getCaret()).setUpdatePolicy(javax.swing.text.DefaultCaret.NEVER_UPDATE);
        area.setFocusable(false);
        area.setOpaque(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setBorder(new EmptyBorder(0, 4, 0, 4));
        area.setFont(Theme.font(size, Font.PLAIN));
        Theme.foreground(area, color);
        Messages.bind(area, () -> {
            String full = source.get();
            boolean cut = limit > 0 && full.length() > limit;
            area.setText(cut ? full.substring(0, limit - 1) + "…\u200E" : full);
            area.setToolTipText(cut ? full : null);
        });
        return area;
    }

    private void addLine(JComponent line, double weight) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.weightx = 1;
        c.weighty = weight;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(0, 0, 10, 6);
        rows.add(line, c);
    }

    private void finishRows() {
        addLine(UiKit.transparent(), 1);                                 // keeps the rows at the top
        Messages.refresh(rows);
        rows.revalidate();
        rows.repaint();
        rows.scrollRectToVisible(new Rectangle(0, 0, 1, 1));
        map.repaint();
    }

    /** Every state has its own sign, so that it can be read without its colour. */
    private enum Look {
        FAILED("✖", "Failed", DANGER), NO_TEST("–", "No test", ACCENT), NOT_RUN("?", "Not run", MUTED),
        REVIEW("!", "To review", SURPRISE), PASSED("✓", "Passed", SUCCESS);

        final String mark, name;
        final Theme.Tone color;

        Look(String mark, String name, Theme.Tone color) {
            this.mark = mark;
            this.name = name;
            this.color = color;
        }

        static Look of(State state) { return valueOf(state.name()); }
    }

    private abstract static class Tile extends JButton {
        Tile(int size, Runnable action) {
            setFont(Theme.font(size, Font.BOLD));
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setMargin(new Insets(0, 0, 0, 0));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addActionListener(event -> action.run());
        }

        /** An outline when all is well, a full colour when something is needed. */
        void paintTile(Graphics graphics, Theme.Tone tone, boolean full, boolean chosen, String text) {
            Graphics2D g = MenuStyle.smooth(graphics);
            boolean active = chosen || getModel().isRollover() || isFocusOwner();
            UiKit.frame(g, 0, 0, getWidth(), getHeight(), 10, active ? 4 : 2, (chosen ? TEXT : tone).color(),
                    (full ? tone : active ? SECONDARY : BACKGROUND).color());
            g.setFont(getFont());
            g.setColor((full ? BACKGROUND : tone).color());
            FontMetrics metrics = g.getFontMetrics();
            g.drawString(text, (getWidth() - metrics.stringWidth(text)) / 2,
                    (getHeight() - metrics.getHeight()) / 2 + metrics.getAscent());
            g.dispose();
        }
    }

    /** One requirement on the map. */
    private final class Cell extends Tile {
        private final Requirement requirement;

        Cell(Requirement requirement) {
            super(13, () -> open(requirement));
            this.requirement = requirement;
            setPreferredSize(new Dimension(22, 32));
            Messages.bind(this, () -> {
                String name = "\u200E" + requirement.id() + ": " + Messages.get(Look.of(requirement.state()).name);
                getAccessibleContext().setAccessibleName(name);
                setToolTipText(name);
            });
        }

        @Override protected void paintComponent(Graphics graphics) {
            Look look = Look.of(requirement.state());
            String text = (getWidth() >= getFont().getSize() * 3 ? look.mark + " " : "") + requirement.number();
            paintTile(graphics, look.color, requirement.state() != State.PASSED, requirement.id().equals(selected), text);
        }
    }

    /** One state with its number of requirements; a press lists them. */
    private final class Filter extends Tile {
        private final Look look;
        private final int count;

        Filter(State state) {
            super(12, () -> showList(Look.of(state).name, data.in(state), "No requirement is in this state."));
            look = Look.of(state);
            count = data.in(state).size();
            setPreferredSize(new Dimension(60, 34));
            Messages.bind(this, () -> {
                setText("\u200E" + look.mark + " " + count + "\u200F \u200E" + Messages.get(look.name));
                getAccessibleContext().setAccessibleName(Messages.get(look.name) + ": " + count);
                setToolTipText(Messages.get(look.name) + ": " + count);
            });
        }

        @Override protected void paintComponent(Graphics graphics) {
            boolean fits = getFontMetrics(getFont()).stringWidth(getText()) < getWidth() - 10;
            paintTile(graphics, look.color, false, false, fits ? getText() : look.mark + " " + count);
        }
    }

    /** One bar for all the requirements, in the colours of their states, from the reading side. */
    private final class Meter extends JComponent {
        Meter() { setPreferredSize(new Dimension(200, 16)); }

        @Override protected void paintComponent(Graphics graphics) {
            if (data == null || data.requirements().isEmpty()) return;
            Graphics2D g = MenuStyle.smooth(graphics);
            int height = Math.min(16, getHeight()), y = (getHeight() - height) / 2, before = 0;
            g.clip(new java.awt.geom.RoundRectangle2D.Float(0, y, getWidth(), height, height, height));
            for (State state : List.of(State.PASSED, State.REVIEW, State.NOT_RUN, State.NO_TEST, State.FAILED)) {
                int next = before + data.in(state).size();
                int from = getWidth() * before / data.requirements().size(), to = getWidth() * next / data.requirements().size();
                g.setColor(Look.of(state).color.color());
                g.fillRect(getComponentOrientation().isLeftToRight() ? from : getWidth() - to, y, to - from, height);
                before = next;
            }
            g.dispose();
        }
    }
}
