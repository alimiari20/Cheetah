package view;

import static view.Theme.Tone.*;

import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import model.*;
import view.RulesMap.Actor;
import view.RulesMap.Kind;
import view.RulesMap.Topic;

/**
 * The rules as a map: under the mouse a square tells its name, and a press on it, or on a button beside the board,
 * shows its rule with a small scene. It has a board of its own and never touches a match.
 */
final class RulesMapPage extends JPanel {
    private static final int STEP = 330, REST = 1100;

    private final List<Topic> jackaroo = RulesMap.jackaroo(), cheetah = RulesMap.cheetah();
    private final Map map = new Map();
    private final JLabel heading = Theme.label("", 23, Font.BOLD, ACCENT);
    private final JTextArea rule = UiKit.area("", 6);
    private final JPanel choices = UiKit.transparent(new BorderLayout());
    private final Choice[] modes = {new Choice(() -> open(false)), new Choice(() -> open(true))};
    private final List<Choice> buttons = new ArrayList<>();
    private boolean hunt;
    private int selected;

    RulesMapPage(boolean cheetahFirst) {
        super(new BorderLayout(18, 12));
        setOpaque(false);
        JPanel tabs = UiKit.transparent(new GridLayout(1, 2, 10, 0));
        for (Choice mode : modes) tabs.add(mode);
        add(tabs, BorderLayout.NORTH);
        add(map, BorderLayout.CENTER);

        rule.setEditable(false);
        rule.setFocusable(false);
        rule.setOpaque(false);
        rule.setBorder(null);
        rule.setFont(Theme.font(16, Font.PLAIN));
        JPanel card = new UiKit.GlassCard(new BorderLayout(0, 12));
        card.setBorder(new EmptyBorder(16, 18, 16, 18));
        card.add(heading, BorderLayout.NORTH);
        card.add(rule, BorderLayout.CENTER);
        JPanel walk = UiKit.transparent(new GridLayout(1, 2, 8, 0));
        JButton back = Theme.button("", false), next = Theme.button("", true);
        back.addActionListener(event -> select(selected - 1));
        next.addActionListener(event -> select(selected + 1));
        walk.add(back);
        walk.add(next);
        card.add(walk, BorderLayout.SOUTH);
        JPanel side = UiKit.transparent(new BorderLayout(0, 12));
        side.add(card, BorderLayout.NORTH);
        side.add(choices, BorderLayout.CENTER);
        JScrollPane scroll = FitWidthPanel.scroll(side);
        JPanel column = UiKit.transparent(new BorderLayout());
        column.add(scroll);
        column.setPreferredSize(new Dimension(430, 400));
        add(column, BorderLayout.LINE_END);
        Messages.bind(this, () -> {
            modes[0].setText("LUDO X JACKAROO");
            modes[1].setText(TeamBoard.t("AGAINST THE CHEETAH", "נגד הצ׳יטה"));
            back.setText(TeamBoard.t("Back", "הקודם"));
            next.setText(TeamBoard.t("Next", "הבא"));
            map.getAccessibleContext().setAccessibleName(TeamBoard.t("Rules map. The same rules are on the buttons.", "מפת החוקים. אותם חוקים נמצאים גם בכפתורים."));
            for (int i = 0; i < buttons.size(); i++) name(buttons.get(i), topics().get(i));
            show(topics().get(selected));
        });
        open(cheetahFirst);
    }

    /** Fills the game window until the back arrow or Escape is pressed. */
    static void open(Window owner, boolean cheetahFirst) {
        Dialogs.showPage(owner, new RulesMapPage(cheetahFirst), "RULES MAP");
    }

    private List<Topic> topics() { return hunt ? cheetah : jackaroo; }
    Topic topic() { return topics().get(selected); }
    Map map() { return map; }

    private void open(boolean cheetah) {
        hunt = cheetah;
        modes[0].choose(!cheetah);
        modes[1].choose(cheetah);
        buttons.clear();
        choices.removeAll();
        JPanel board = UiKit.transparent(new GridLayout(0, 2, 8, 8)), die = UiKit.transparent(new GridLayout(0, 7, 6, 6));
        for (int i = 0; i < topics().size(); i++) {
            int at = i;
            Choice button = new Choice(() -> select(at));
            Topic topic = topics().get(i);
            name(button, topic);
            buttons.add(button);
            (topic.sign().isEmpty() ? board : die).add(button);
        }
        choices.add(board, BorderLayout.NORTH);
        if (die.getComponentCount() > 0) {
            JPanel under = UiKit.transparent(new BorderLayout());
            die.setBorder(new EmptyBorder(10, 0, 0, 0));
            under.add(die, BorderLayout.NORTH);
            choices.add(under, BorderLayout.CENTER);
        }
        choices.applyComponentOrientation(Messages.orientation());
        select(0);
        choices.revalidate();
        choices.repaint();
    }

    private static void name(Choice button, Topic topic) {
        button.setText(topic.sign().isEmpty() ? topic.heading() : topic.sign());
        button.getAccessibleContext().setAccessibleName(topic.heading());
    }

    void select(int index) {
        selected = Math.floorMod(index, topics().size());
        for (int i = 0; i < buttons.size(); i++) buttons.get(i).choose(i == selected);
        show(topic());
        map.play(topic());
    }

    private void show(Topic topic) {
        heading.setText(topic.heading());
        rule.setText(topic.rule());
        revalidate();
    }

    /** The first rule about squares of this kind. */
    private int about(Kind kind) {
        for (int i = 0; i < topics().size(); i++) if (topics().get(i).kind() == kind) return i;
        return -1;
    }

    /** One choice of several; the chosen one is bright. */
    private static final class Choice extends JButton {
        private boolean chosen;

        Choice(Runnable action) {
            setFont(Theme.font(14, Font.BOLD));
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setRolloverEnabled(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addActionListener(event -> action.run());
        }

        void choose(boolean chosen) {
            this.chosen = chosen;
            getAccessibleContext().setAccessibleDescription(chosen ? TeamBoard.t("Selected", "נבחר") : "");
            repaint();
        }

        @Override public Dimension getPreferredSize() {
            FontMetrics letters = getFontMetrics(getFont());
            return new Dimension(letters.stringWidth(getText()) + 24, letters.getHeight() + 20);
        }

        @Override public Dimension getMinimumSize() { return getPreferredSize(); }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = MenuStyle.smooth(graphics);
            UiKit.paintButton(g, this, chosen, false, getModel().isRollover() ? 1 : 0);
            g.setFont(getFont());
            g.setColor((chosen ? ON_PRIMARY : ON_BUTTON).color());
            FontMetrics letters = g.getFontMetrics();
            g.drawString(getText(), (getWidth() - letters.stringWidth(getText())) / 2,
                    (getHeight() - letters.getHeight()) / 2 + letters.getAscent());
            g.dispose();
        }
    }

    /** The board of the map with the scene of the chosen rule on it. */
    final class Map extends JPanel {
        private final Board board = new GameEngine(new BoardRepository())
                .start(Difficulty.EASY, List.of("1", "2", "3", "4"), 0, List.of(PlayerColor.values())).board();
        private final List<String> path = board.path(PlayerColor.RED);
        private final Timer motion = new Timer(33, event -> repaint());
        private Topic scene;
        private long started;
        private String hovered;

        Map() {
            super(new BorderLayout());
            setOpaque(false);
            setPreferredSize(new Dimension(560, 560));
            BoardPanel picture = new BoardPanel(false);
            picture.leaveOutHeroes();
            picture.setSession(new GameEngine(new BoardRepository())
                    .start(Difficulty.EASY, List.of("1", "2", "3", "4"), 0, List.of(PlayerColor.values())));
            add(picture);
            MouseAdapter mouse = new MouseAdapter() {
                @Override public void mouseMoved(MouseEvent event) { hover(squareAt(event.getPoint())); }
                @Override public void mouseExited(MouseEvent event) { hover(null); }
                @Override public void mousePressed(MouseEvent event) {
                    int topic = about(kind(squareAt(event.getPoint())));
                    if (topic >= 0) select(topic);
                }
            };
            picture.addMouseListener(mouse);
            picture.addMouseMotionListener(mouse);
            addHierarchyListener(event -> { if (isShowing() && moves()) motion.start(); else motion.stop(); });
        }

        private boolean moves() { return !PlayerMenuPage.still() && scene != null && scene.scene().get(0).places().size() > 1; }

        void play(Topic topic) {
            scene = topic;
            started = System.nanoTime();
            if (isShowing() && moves()) motion.start();
            else motion.stop();
            repaint();
        }

        private void hover(String square) {
            if (java.util.Objects.equals(square, hovered)) return;
            hovered = square;
            setCursor(Cursor.getPredefinedCursor(about(kind(square)) < 0 ? Cursor.DEFAULT_CURSOR : Cursor.HAND_CURSOR));
            repaint();
        }

        double unit() { return Math.min((getWidth() - 22.0) / board.size(), (getHeight() - 22.0) / board.size()); }
        private double left() { return (getWidth() - unit() * board.size()) / 2; }
        private double top() { return (getHeight() - unit() * board.size()) / 2; }

        String squareAt(Point point) {
            if (unit() <= 0) return null;
            int column = (int) Math.floor((point.x - left()) / unit()) + 1, row = (int) Math.floor((point.y - top()) / unit()) + 1;
            Board.Cell cell = board.cell(row, column);
            return cell == null ? null : cell.id();
        }

        Kind kind(String square) {
            if (square == null) return null;
            if (hunt && scene != null)
                for (Actor actor : scene.scene())
                    if (actor.color() == null && path.get(actor.places().get((int) picture())).equals(square)) return Kind.CHEETAH;
            Board.Cell cell = board.cell(square);
            return switch (cell.type()) {
                case "castle" -> Kind.CASTLE;
                case "homePath" -> Kind.PATH_HOME;
                case "homeCenter" -> Kind.HOME;
                default -> switch (cell.symbol()) {
                    case "star" -> Kind.STAR;
                    case "start" -> Kind.START;
                    default -> Kind.TRACK;
                };
            };
        }

        /** Which picture of the scene is shown now, with the part of the way to the next one; without motion the last. */
        private double picture() {
            int last = scene.scene().get(0).places().size() - 1;
            if (!moves()) return last;
            long age = (System.nanoTime() - started) / 1_000_000 % (REST + (long) last * STEP + REST);
            return Math.max(0, Math.min(last, (age - REST) / (double) STEP));
        }

        private double[] place(Actor actor, int at) {
            int square = actor.places().get(at);
            if (square == RulesMap.CASTLE) return BoardPanel.yardSpot(BoardPanel.castleArea(board, actor.color(), left(), top(), unit()), actor.number());
            var position = Board.Position.parse(path.get(square));
            return new double[]{left() + (position.column() - .5) * unit(), top() + (position.row() - .5) * unit()};
        }

        @Override protected void paintChildren(Graphics graphics) {
            super.paintChildren(graphics);
            if (scene == null || unit() <= 0) return;
            Graphics2D g = MenuStyle.smooth(graphics);
            Kind lit = kind(hovered);
            if (lit != null && lit != Kind.CHEETAH && about(lit) >= 0)
                for (Board.Cell cell : board.cells()) if (kind(cell.id()) == lit) mark(g, cell.id(), PRIMARY.color(), false);
            double now = picture();
            for (Actor actor : scene.scene()) if (!moves() || actor.places().get(0) >= 0 && now < 1) trail(g, actor);
            for (Actor actor : scene.scene()) paint(g, actor, now);
            if (lit != null && about(lit) >= 0) bubble(g, topics().get(about(lit)).heading());
            g.dispose();
        }

        private void mark(Graphics2D g, String square, Color color, boolean strong) {
            var at = Board.Position.parse(square);
            var frame = new RoundRectangle2D.Double(left() + (at.column() - .94) * unit(), top() + (at.row() - .94) * unit(), unit() * .88, unit() * .88, unit() * .3, unit() * .3);
            g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), strong ? 120 : 70));
            g.fill(frame);
            g.setStroke(new BasicStroke((float) Math.max(1.5, unit() * .08)));
            g.setColor(color);
            g.draw(frame);
        }

        /** Where a figure will stop: orange for the cheetah, as in a match. */
        private void trail(Graphics2D g, Actor actor) {
            int end = actor.places().get(actor.places().size() - 1);
            if (end >= 0 && end < path.size() - 1 && actor.places().get(0) != end)
                mark(g, path.get(end), actor.color() == null ? CheetahArt.FORECAST : Theme.player(actor.color()), true);
        }

        private void paint(Graphics2D g, Actor actor, double now) {
            int at = (int) now, next = Math.min(at + 1, actor.places().size() - 1);
            double part = now - at;
            double[] from = place(actor, at), to = place(actor, next);
            boolean moving = !actor.places().get(at).equals(actor.places().get(next));
            double lift = moving ? Math.sin(Math.PI * part) * unit() * .3 : 0, aside = shares(actor, at, next) ? (actor.number() == 0 ? -.2 : .2) * unit() : 0;
            double x = from[0] + (to[0] - from[0]) * part + aside, y = from[1] + (to[1] - from[1]) * part - lift;
            if (actor.color() == null) CheetahArt.paint(g, x, y, unit() * 1.5);
            else BoardPanel.paintHero(g, actor.number(), Theme.player(actor.color()), x, y, unit() * .82, false);
        }

        private boolean shares(Actor actor, int at, int next) {
            for (Actor other : scene.scene())
                if (other != actor && other.color() != null && actor.color() != null && actor.places().get(at) >= 0
                        && other.number() != actor.number() && other.places().get(next).equals(actor.places().get(next))) return true;
            return false;
        }

        /** The name of the square under the mouse. */
        private void bubble(Graphics2D g, String text) {
            var at = Board.Position.parse(hovered);
            g.setFont(Theme.font(14, Font.BOLD));
            FontMetrics letters = g.getFontMetrics();
            int width = letters.stringWidth(text) + 24, height = letters.getHeight() + 12;
            double x = left() + (at.column() - .5) * unit() - width / 2.0, y = top() + (at.row() - 1) * unit() - height - 5;
            if (y < 0) y = top() + at.row() * unit() + 5;
            x = Math.max(2, Math.min(getWidth() - width - 2, x));
            UiKit.frame(g, x, y, width, height, 14, 2, PRIMARY_EDGE.color(), SURFACE.color());
            g.setColor(TEXT.color());
            g.drawString(text, (float) x + 12, (float) y + 6 + letters.getAscent());
        }
    }
}
