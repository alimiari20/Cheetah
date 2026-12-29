package view;

import static view.Theme.Tone.*;

import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.*;
import model.*;
import view.RulesMap.Actor;
import view.RulesMap.Kind;
import view.RulesMap.Topic;

/** A small board that plays the scene of one rule again and again. It has heroes of its own and never touches a match. */
final class RulesScene extends JPanel {
    private static final int STEP = 330, REST = 1100;
    private final Board board;
    private final List<String> path;
    private final Timer motion = new Timer(33, event -> step());
    private Topic scene;
    private long started;
    private double shown;                                  // the moment of the scene that is on the screen now

    /** @param pressed gets the kind of the square that was pressed */
    RulesScene(Consumer<Kind> pressed) {
        super(new BorderLayout());
        setOpaque(false);
        setPreferredSize(new Dimension(250, 250));
        GameSession session = new GameEngine(new BoardRepository())
                .start(Difficulty.EASY, List.of("1", "2", "3", "4"), 0, List.of(PlayerColor.values()));
        board = session.board();
        path = board.path(PlayerColor.RED);
        BoardPanel picture = new BoardPanel(false);
        picture.leaveOutHeroes();
        picture.setSession(session);
        picture.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent event) {
                Kind kind = kind(squareAt(event.getPoint()));
                if (kind != null) pressed.accept(kind);
            }
        });
        add(picture);
        addHierarchyListener(event -> { if (isShowing() && moves()) motion.start(); else motion.stop(); });
    }

    private boolean moves() { return !PlayerMenuPage.still() && scene != null && scene.scene().get(0).places().size() > 1; }

    void play(Topic topic) {
        scene = topic;
        started = System.nanoTime();
        shown = picture();
        if (isShowing() && moves()) motion.start();
        else motion.stop();
        repaint();
    }

    private double unit() { return Math.min((getWidth() - 22.0) / board.size(), (getHeight() - 22.0) / board.size()); }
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

    /** Paints only what moved: nothing while the scene rests, and otherwise the squares around the figures. */
    private void step() {
        double before = shown, now = picture();
        if (now == before) return;
        shown = now;
        if (before < 1 != now < 1 || now < before) {         // the frames of the ends come or go
            repaint();
            return;
        }
        for (Actor actor : scene.scene()) {
            around(actor, before);
            around(actor, now);
        }
    }

    private void around(Actor actor, double moment) {
        int at = (int) moment, next = Math.min(at + 1, actor.places().size() - 1);
        double[] from = place(actor, at), to = place(actor, next);
        double part = moment - at, room = unit() * 2;
        repaint((int) (from[0] + (to[0] - from[0]) * part - room), (int) (from[1] + (to[1] - from[1]) * part - room),
                (int) (2 * room) + 2, (int) (2 * room) + 2);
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
        double now = picture();
        for (Actor actor : scene.scene()) if (!moves() || now < 1) end(g, actor);
        for (Actor actor : scene.scene()) paint(g, actor, now);
        g.dispose();
    }

    /** Where a figure will stop: orange for the cheetah, as in a match. */
    private void end(Graphics2D g, Actor actor) {
        int end = actor.places().get(actor.places().size() - 1);
        if (end < 0 || end >= path.size() - 1 || actor.places().get(0) == end) return;
        Color color = actor.color() == null ? CheetahArt.FORECAST : Theme.player(actor.color());
        var at = Board.Position.parse(path.get(end));
        var frame = new RoundRectangle2D.Double(left() + (at.column() - .94) * unit(), top() + (at.row() - .94) * unit(), unit() * .88, unit() * .88, unit() * .3, unit() * .3);
        g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 120));
        g.fill(frame);
        g.setStroke(new BasicStroke((float) Math.max(1.5, unit() * .08)));
        g.setColor(color);
        g.draw(frame);
    }

    private void paint(Graphics2D g, Actor actor, double now) {
        int at = (int) now, next = Math.min(at + 1, actor.places().size() - 1);
        double part = now - at;
        double[] from = place(actor, at), to = place(actor, next);
        boolean moving = !actor.places().get(at).equals(actor.places().get(next));
        double lift = moving ? Math.sin(Math.PI * part) * unit() * .3 : 0, aside = shares(actor, at, next) ? (actor.number() == 0 ? -.2 : .2) * unit() : 0;
        double x = from[0] + (to[0] - from[0]) * part + aside, y = from[1] + (to[1] - from[1]) * part - lift;
        if (actor.color() == null) CheetahArt.paint(g, x, y, unit() * 1.9);
        else BoardPanel.paintHero(g, actor.number(), Theme.player(actor.color()), x, y, unit() * 1.05, false);
    }

    private boolean shares(Actor actor, int at, int next) {
        for (Actor other : scene.scene())
            if (other != actor && other.color() != null && actor.color() != null && actor.places().get(at) >= 0
                    && other.number() != actor.number() && other.places().get(next).equals(actor.places().get(next))) return true;
        return false;
    }
}
