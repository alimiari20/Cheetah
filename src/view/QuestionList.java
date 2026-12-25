package view;

import static view.Theme.Tone.*;

import java.awt.*;
import java.awt.event.MouseEvent;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import model.Question;

/** The questions of the bank; every row ends with a pencil that edits it and a trash can that deletes it. */
final class QuestionList extends JList<Question> {
    private static final int BUTTON = 34, GAP = 8, MARGIN = 10;
    /** The part of a row that its text leaves free for the two buttons. */
    private static final int ACTIONS_WIDTH = MARGIN + 2 * BUTTON + 2 * GAP;

    /** One of the two round buttons of a row. */
    private record Target(int row, ActionIcon action) {}

    private final Consumer<Question> edit, delete;
    private Target hovered, pressed;
    private boolean deletable = true;

    QuestionList(ListModel<Question> entries, Consumer<Question> edit, Consumer<Question> delete) {
        super(entries);
        this.edit = edit;
        this.delete = delete;
        setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        Theme.background(this, BACKGROUND);
        Theme.foreground(this, TEXT);
        Theme.listSelection(this);
        setFixedCellHeight(66);
        setFont(Theme.font(12, Font.BOLD));
        setToolTipText("");
        setCellRenderer((list, question, index, selected, focus) -> row(question, selected));
    }

    /** At the minimum of 30 questions the trash cans turn grey; a press then explains why. */
    void setDeletable(boolean deletable) {
        this.deletable = deletable;
        repaint();
    }

    private boolean leftToRight() { return getComponentOrientation().isLeftToRight(); }

    private JPanel row(Question q, boolean selected) {
        JPanel row = UiKit.transparent(new BorderLayout(0, 3));
        row.setBorder(leftToRight() ? new EmptyBorder(8, 11, 8, ACTIONS_WIDTH) : new EmptyBorder(8, ACTIONS_WIDTH, 8, 11));
        row.setOpaque(true);
        row.setBackground((selected ? SECONDARY : BACKGROUND).color());
        String text = q.text().replaceAll("\\s+", " ");
        if (text.length() > 86) text = text.substring(0, 83) + "…";
        JLabel prompt = new JLabel(text);
        prompt.setFont(Theme.font(12, Font.BOLD));
        Theme.foreground(prompt, TEXT);
        row.add(prompt, BorderLayout.CENTER);
        row.add(MenuStyle.label(Messages.get(q.difficulty().name()) + "   •   " + Messages.get(q.category()),
                10, Font.PLAIN, MUTED), BorderLayout.SOUTH);
        row.applyComponentOrientation(getComponentOrientation());     // a renderer does not inherit it
        return row;
    }

    /** The place of a button in the list; the pencil comes first in the reading direction. */
    Rectangle buttonBounds(int row, ActionIcon action) {
        Rectangle cell = getCellBounds(row, row);
        int fromEnd = MARGIN + (action == ActionIcon.TRASH ? 0 : BUTTON + GAP);
        int x = leftToRight() ? cell.x + cell.width - fromEnd - BUTTON : cell.x + fromEnd;
        return new Rectangle(x, cell.y + (cell.height - BUTTON) / 2, BUTTON, BUTTON);
    }

    private int rowAt(Point point) {
        int row = locationToIndex(point);
        return row >= 0 && getCellBounds(row, row).contains(point) ? row : -1;
    }

    private Target targetAt(Point point) {
        int row = isEnabled() ? rowAt(point) : -1;
        if (row >= 0) for (ActionIcon action : ActionIcon.values())
            if (buttonBounds(row, action).contains(point)) return new Target(row, action);
        return null;
    }

    @Override public boolean getScrollableTracksViewportWidth() { return true; }

    @Override public String getToolTipText(MouseEvent event) {
        Target target = targetAt(event.getPoint());
        if (target != null) return Messages.get(target.action() == ActionIcon.PENCIL ? "Edit question" : "Delete question");
        int row = rowAt(event.getPoint());
        return row >= 0 ? getModel().getElementAt(row).text() : null;
    }

    @Override protected void processMouseEvent(MouseEvent event) {
        Target target = event.getID() == MouseEvent.MOUSE_EXITED ? null : targetAt(event.getPoint());
        Target chosen = null;
        if (event.getID() == MouseEvent.MOUSE_PRESSED) {
            pressed = SwingUtilities.isLeftMouseButton(event) ? target : null;
            if (pressed != null) event.consume();              // the button acts, so the press does not select the row
        } else if (event.getID() == MouseEvent.MOUSE_RELEASED && pressed != null) {
            if (pressed.equals(target)) chosen = target;
            pressed = null;
            event.consume();
        }
        hover(target);
        super.processMouseEvent(event);
        if (chosen != null) {
            Question question = getModel().getElementAt(chosen.row());
            (chosen.action() == ActionIcon.PENCIL ? edit : delete).accept(question);
        }
    }

    @Override protected void processMouseMotionEvent(MouseEvent event) {
        if (pressed != null) event.consume();
        hover(targetAt(event.getPoint()));
        super.processMouseMotionEvent(event);
    }

    private void hover(Target target) {
        if (java.util.Objects.equals(hovered, target)) return;
        hovered = target;
        setCursor(target == null ? null : Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        repaint();
    }

    @Override protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Rectangle clip = graphics.getClipBounds();
        int first = locationToIndex(clip.getLocation());
        int last = locationToIndex(new Point(clip.x, clip.y + clip.height));
        if (first < 0) return;
        Graphics2D g = MenuStyle.smooth(graphics);
        for (int row = first; row <= last; row++)
            for (ActionIcon action : ActionIcon.values()) paintButton(g, new Target(row, action));
        g.dispose();
    }

    private void paintButton(Graphics2D g, Target target) {
        Rectangle at = buttonBounds(target.row(), target.action());
        boolean available = isEnabled() && (target.action() == ActionIcon.PENCIL || deletable);
        boolean filled = available && target.equals(hovered);
        Color ink = (!available ? MUTED : target.action() == ActionIcon.PENCIL ? ACCENT : DANGER).color();
        g.setColor(filled ? ink : SURFACE.color());
        g.fillOval(at.x, at.y, at.width - 1, at.height - 1);
        g.setColor(available ? ink : BORDER.color());
        g.drawOval(at.x, at.y, at.width - 1, at.height - 1);
        g.setColor(filled ? BACKGROUND.color() : ink);
        ActionIcon icon = target.action();
        icon.paintIcon(this, g, at.x + (at.width - icon.getIconWidth()) / 2, at.y + (at.height - icon.getIconHeight()) / 2);
    }
}
