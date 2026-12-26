package view;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;

/**
 * A dialog that opens inside the game window instead of in a window of its own. For the code that uses it nothing
 * changes: {@code setVisible(true)} still waits for the answer. Its content lies in the layered pane of the game
 * window, over everything else, and until it closes the screen below gets no clicks and no keys.
 *
 * <p>A short prompt is a card over the darkened screen. A {@link #page} fills the window and has a back arrow, which
 * does what the X of a window did ({@code WINDOW_CLOSING}), so a dialog that must be answered stays open.
 */
class GameDialog extends JDialog {
    /** Above the game and its banners; the lists of combo boxes open above it. */
    static final int LAYER = JLayeredPane.MODAL_LAYER;
    /** Client property of a page's content: the page behind it paints the background. */
    static final String BARE = "GameDialog.bare";
    /** Client property of the root pane of a card with round corners. */
    static final String ROUND = "GameDialog.round";
    private static final int CORNER = 40;
    private static final int EDGE = 4;
    private static final double GROWTH = 1.3;
    private final boolean page;
    private Sheet sheet;

    /** A short prompt over the screen. */
    GameDialog(Window owner, String title) { this(owner, title, false); }

    private GameDialog(Window owner, String title, boolean page) {
        super(owner, title, ModalityType.APPLICATION_MODAL);
        this.page = page;
        setUndecorated(true);
    }

    /** For a subclass that fills the window. */
    static class Page extends GameDialog {
        Page(Window owner, String title) { super(owner, title, true); }
    }

    /** A full step of the game: it fills the window and has a back arrow. */
    static GameDialog page(Window owner, String title) { return new Page(owner, title); }

    final boolean isPage() { return page; }

    /** What the X of a window does. */
    final void goBack() { dispatchEvent(new WindowEvent(this, WindowEvent.WINDOW_CLOSING)); }

    // ---- the dialogs that are open in a game window

    /** The uppermost dialog inside this window, or null. */
    static GameDialog top(JFrame frame) {
        for (Component part : frame.getLayeredPane().getComponentsInLayer(LAYER))      // the uppermost one comes first
            if (part instanceof Sheet open) return open.dialog();
        return null;
    }

    private JFrame gameWindow() {
        Window window = getOwner();
        while (window instanceof JDialog) window = window.getOwner();
        return window instanceof JFrame frame && frame.isShowing() ? frame : null;
    }

    // ---- opening and closing

    @Override public void setVisible(boolean visible) {
        if (!visible) {
            leave();
            super.setVisible(false);
            return;
        }
        if (sheet != null) return;
        JFrame frame = gameWindow();
        if (frame == null) {                                  // no game window to open in, for example before it is shown
            super.setVisible(true);
            return;
        }
        if (!isDisplayable()) addNotify();                    // so that closing is reported and a new look reaches it
        sheet = new Sheet(frame);
        Sheet open = sheet;
        open.enter();
        dispatchEvent(new WindowEvent(this, WindowEvent.WINDOW_OPENED));
        if (sheet == open) open.loop.enter();                 // events go on, and this call waits, as in a modal dialog
    }

    @Override public void dispose() {
        leave();
        super.dispose();
    }

    private void leave() {
        Sheet open = sheet;
        if (open == null) return;
        sheet = null;
        open.exit();
        setRootPaneCheckingEnabled(false);                    // the content is the dialog's own again
        try { add(getRootPane(), BorderLayout.CENTER); } finally { setRootPaneCheckingEnabled(true); }
        open.loop.exit();
    }

    // ---- while it is open inside the game window its state is that of its sheet

    @Override public boolean isShowing() { return sheet != null ? sheet.isShowing() : super.isShowing(); }
    @Override public boolean isVisible() { return sheet != null || super.isVisible(); }

    @Override public boolean isActive() {
        if (sheet == null) return super.isActive();
        return top(sheet.frame) == this
                && KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow() == sheet.frame;
    }

    @Override public Component[] getComponents() {
        return sheet != null ? new Component[]{getRootPane()} : super.getComponents();
    }

    @Override public Dimension getPreferredSize() {
        return sheet != null && !isPreferredSizeSet() ? getRootPane().getPreferredSize() : super.getPreferredSize();
    }

    @Override public void pack() {
        if (sheet == null) super.pack();
        else setSize(getPreferredSize());
    }

    @Override public void validate() {
        if (sheet == null) {
            super.validate();
            return;
        }
        sheet.invalidate();
        sheet.validate();
    }

    @Override public void setBounds(int x, int y, int width, int height) {
        super.setBounds(x, y, width, height);
        if (sheet != null) {
            sheet.revalidate();
            sheet.repaint();
        }
    }

    /** Covers the whole game window and holds the content of the dialog. */
    private final class Sheet extends JPanel {
        private final JFrame frame;
        private final SecondaryLoop loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
        private final Component focusBefore;
        private final KeyEventDispatcher keys = this::strayKey;
        private final ComponentAdapter follow = new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent event) { fill(); }
        };

        Sheet(JFrame frame) {
            super(null);
            this.frame = frame;
            focusBefore = frame.getMostRecentFocusOwner();
            setOpaque(false);
            setFocusCycleRoot(true);
            setFocusTraversalPolicy(new LayoutFocusTraversalPolicy());
            addMouseListener(new MouseAdapter() {});          // the screen below gets no clicks
            addMouseMotionListener(new MouseMotionAdapter() {});
            addMouseWheelListener(event -> {});
            setCursor(Cursor.getDefaultCursor());
        }

        GameDialog dialog() { return GameDialog.this; }

        void enter() {
            MenuSelectionManager.defaultManager().clearSelectedPath();
            JLayeredPane pane = frame.getLayeredPane();
            JButton main = content().getDefaultButton();
            add(content());
            pane.add(this, Integer.valueOf(LAYER), 0);
            content().setDefaultButton(main);                 // a button that changes its window is no longer the one Enter presses
            pane.addComponentListener(follow);
            getAccessibleContext().setAccessibleName(getTitle());
            fill();
            validate();
            KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(keys);
            changed();
            takeFocus();
        }

        void exit() {
            // An open list of a combo box lies in the same pane: it goes first, or it would leave the pane while this does.
            MenuSelectionManager.defaultManager().clearSelectedPath();
            KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(keys);
            JLayeredPane pane = frame.getLayeredPane();
            pane.removeComponentListener(follow);
            pane.remove(this);
            pane.repaint();
            changed();
            if (top(frame) != null && (focusBefore == null || !focusBefore.isShowing())) top(frame).sheet.takeFocus();
            else if (focusBefore != null && focusBefore.isShowing()) focusBefore.requestFocusInWindow();
        }

        private void changed() { if (frame instanceof GameFrame game) game.dialogsChanged(); }

        private void fill() {
            JLayeredPane pane = frame.getLayeredPane();
            setBounds(0, 0, pane.getWidth(), pane.getHeight());
        }

        /**
         * The dialog takes the keys, but no button is chosen yet: Space or Enter must not go back or say yes by
         * accident. Tab goes to the first control, and Enter presses the main button when there is one.
         */
        private void takeFocus() {
            Container first = content().getContentPane();
            first.setFocusable(true);
            first.getAccessibleContext().setAccessibleName(getTitle());
            Window active = KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow();
            if (active != null && active != frame && active.getOwner() == frame) first.requestFocus();   // the accessibility sidebar
            else first.requestFocusInWindow();
        }

        /** Keys never reach the game below, also when nothing in the dialog has the focus, for example after a click beside it. */
        private boolean strayKey(KeyEvent event) {
            KeyboardFocusManager manager = KeyboardFocusManager.getCurrentKeyboardFocusManager();
            Component focus = event.getComponent();
            if (top(frame) != GameDialog.this || manager.getFocusedWindow() != frame
                    || focus != null && SwingUtilities.isDescendingFrom(focus, this)) return false;
            if (closesWindow(event)) return false;
            if (event.getID() == KeyEvent.KEY_PRESSED) {
                takeFocus();
                shortcut(content(), event);
            }
            return true;
        }

        /** The last stop for a key pressed in the dialog: its own shortcuts work, those of the game window do not. */
        @Override protected boolean processKeyBinding(KeyStroke stroke, KeyEvent event, int condition, boolean pressed) {
            if (super.processKeyBinding(stroke, event, condition, pressed)) return true;
            if (condition != WHEN_ANCESTOR_OF_FOCUSED_COMPONENT) return false;
            shortcut(content(), event);
            return !closesWindow(event);
        }

        private static boolean closesWindow(KeyEvent event) {
            return event.isAltDown() && event.getKeyCode() == KeyEvent.VK_F4;
        }

        private static boolean shortcut(Component part, KeyEvent event) {
            if (!part.isVisible() || !(part instanceof Container container)) return false;
            if (part instanceof JComponent swing && swing.isEnabled()) {
                Object name = swing.getInputMap(WHEN_IN_FOCUSED_WINDOW).get(KeyStroke.getKeyStrokeForEvent(event));
                Action action = name == null ? null : swing.getActionMap().get(name);
                if (action != null && SwingUtilities.notifyAction(action, KeyStroke.getKeyStrokeForEvent(event), event,
                        swing, event.getModifiersEx())) return true;
            }
            for (Component child : container.getComponents()) if (shortcut(child, event)) return true;
            return false;
        }

        @Override public void doLayout() {
            Dimension wanted = GameDialog.this.getSize();
            if (page) {
                content().setBounds(0, 0, getWidth(), getHeight());
                return;
            }
            int width = Math.min(wanted.width, getWidth() - 2 * EDGE), height = Math.min(wanted.height, getHeight() - 2 * EDGE);
            content().setBounds((getWidth() - width) / 2, (getHeight() - height) / 2, width, height);
        }

        @Override protected void paintComponent(Graphics graphics) {
            if (page) return;
            Graphics2D g = MenuStyle.smooth(graphics);
            g.setColor(Theme.Tone.SCRIM.color());
            g.fillRect(0, 0, getWidth(), getHeight());
            Rectangle card = content().getBounds();
            card.grow(EDGE, EDGE);
            g.setColor(Theme.Tone.OUTLINE.color());
            fill(g, card, 2 * EDGE);
            card.grow(-1, -1);
            g.setColor(Theme.Tone.BUTTON_EDGE.color());
            fill(g, card, 2 * EDGE - 2);
            g.dispose();
        }

        private boolean round() { return content().getClientProperty(ROUND) != null; }

        private void fill(Graphics2D g, Rectangle card, int wider) {
            if (round()) g.fillRoundRect(card.x, card.y, card.width, card.height, CORNER + wider, CORNER + wider);
            else g.fill(card);
        }

        @Override protected void paintChildren(Graphics graphics) {
            if (page || !round()) {
                super.paintChildren(graphics);
                return;
            }
            Rectangle card = content().getBounds();
            Shape corners = new java.awt.geom.RoundRectangle2D.Double(card.x, card.y, card.width, card.height, CORNER, CORNER);
            Graphics2D g = MenuStyle.smooth(graphics);
            g.clip(corners);
            super.paintChildren(g);
            g.dispose();
            Graphics2D line = MenuStyle.smooth(graphics);         // a clip has hard steps: a thin line makes them smooth
            line.setColor(Theme.Tone.BUTTON_EDGE.color());
            line.setStroke(new BasicStroke(2));
            line.draw(corners);
            line.dispose();
        }

        private JRootPane content() { return GameDialog.this.getRootPane(); }
    }

    /** The body of a page: in the middle of a large window it grows a little, and the scenery fills the rest. */
    static final class PageBody extends JPanel {
        private final GameDialog dialog;

        PageBody(GameDialog dialog, Component body) {
            super(null);
            this.dialog = dialog;
            if (body instanceof JComponent content) {
                content.putClientProperty(BARE, true);
                content.setOpaque(false);
            }
            add(body);
        }

        @Override public Dimension getPreferredSize() { return getComponent(0).getPreferredSize(); }

        @Override public void doLayout() {
            Dimension wanted = dialog.getSize();
            int width = Math.min(getWidth(), (int) (wanted.width * GROWTH));
            int height = Math.min(getHeight(), (int) (wanted.height * GROWTH));
            getComponent(0).setBounds((getWidth() - width) / 2, (getHeight() - height) / 2, width, height);
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = MenuStyle.smooth(graphics);
            if (Theme.isDeluxe()) SunsetScene.paint(g, this, cheetah());
            else Savanna.paintVeiled(g, getWidth(), getHeight());
            g.dispose();
        }

        /** Where the page wants the cheetah of the 2 vs 2 mode; from right to left it is on the other side. */
        private Double cheetah() {
            Object place = getComponent(0) instanceof JComponent body ? body.getClientProperty(SunsetScene.CHEETAH) : null;
            if (!(place instanceof Double x)) return null;
            return getComponent(0).getComponentOrientation().isLeftToRight() ? x : 1 - x;
        }
    }
}
