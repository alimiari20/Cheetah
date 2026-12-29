package view;

import java.awt.*;
import java.awt.event.HierarchyEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import model.PlayerColor;

/**
 * The first page of the 2 vs 2 mode. It is the place of the main menu: the title and the panel stand where they stood,
 * evening comes, and the cheetah and the heroes walk from their places in the menu to their two teams. BACK plays it the
 * other way. With reduced motion the page shows the last picture at once and nothing on it moves.
 */
final class SunsetEntry extends JPanel {
  static final int COMING = 1700, GOING = 1000;
  private static final PlayerColor[] COLORS = {PlayerColor.GREEN, PlayerColor.RED, PlayerColor.YELLOW, PlayerColor.BLUE};
  private static final int[] HEROES = {3, 0, 1, 2};
  /** The middle of each hero from the middle of the free part, and how far behind the first row it stands, in units. */
  private static final double[] PLACES = {270, -270, -448, 448}, BEHIND = {0, 0, 24, 24};

  private final JComponent free = new Cast();
  private final long opened = System.nanoTime();
  private final Timer motion = new Timer(33, event -> advance()), clouds = new Timer(100, event -> moveClouds());
  /** 0 is the main menu, 1 the evening with the two teams. */
  private double evening;
  private long started = System.nanoTime();
  private Runnable gone;

  SunsetEntry(JComponent card, boolean arrived) {
    super(new BorderLayout(0, 12));
    setOpaque(false);
    setBorder(new EmptyBorder(20, 32, 20, 32));
    evening = arrived || PlayerMenuPage.still() ? 1 : 0;
    JPanel top = UiKit.transparent(new BorderLayout(12, 0));
    top.add(new GameTitle(), BorderLayout.LINE_START);
    JPanel corner = UiKit.transparent(new BorderLayout());
    corner.add(new RulesHint(false, () -> RulesMapPage.open(SwingUtilities.getWindowAncestor(this), false)), BorderLayout.NORTH);
    top.add(corner, BorderLayout.LINE_END);
    add(top, BorderLayout.NORTH);
    JPanel side = UiKit.transparent(new GridBagLayout());
    GridBagConstraints middle = new GridBagConstraints();
    middle.weightx = 1;
    middle.fill = GridBagConstraints.HORIZONTAL;
    side.add(card, middle);
    JPanel center = UiKit.transparent(new BorderLayout(18, 0));
    center.add(FitWidthPanel.scroll(side), BorderLayout.LINE_START);
    center.add(free, BorderLayout.CENTER);
    add(center, BorderLayout.CENTER);
    // as high as the row of buttons below the main menu, so everything above keeps its place
    // (large text needs that room for the panel itself)
    if (TextScale.textFactor() <= 1.25)
      add(Box.createVerticalStrut(MenuStyle.button("EXIT", false).getPreferredSize().height), BorderLayout.SOUTH);
    Messages.bind(this, () -> getAccessibleContext().setAccessibleName(TeamBoard.team(1, "") + " · " + TeamBoard.team(2, "")));
    clouds.setCoalesce(true);
    addHierarchyListener(event -> {
      if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) == 0) return;
      if (isShowing()) {
        started = System.nanoTime();
        motion.start();
        clouds.start();
      } else {
        motion.stop();
        clouds.stop();
      }
    });
  }

  /** The way back to the main menu; {@code then} runs when the picture is that of the menu again. */
  void leave(Runnable then) {
    if (gone != null) return;
    if (PlayerMenuPage.still() || !isShowing()) {
      then.run();
      return;
    }
    gone = then;
    started = System.nanoTime();
    motion.setDelay(33);
    motion.restart();
  }

  double evening() { return evening; }

  private void advance() {
    if (PlayerMenuPage.still()) {
      if (evening < 1) {
        evening = 1;
        repaint();
      }
      return;
    }
    double part = (System.nanoTime() - started) / 1_000_000.0;
    if (gone != null) {
      evening = Math.max(0, 1 - part / GOING);
      repaint();
      if (evening > 0) return;
      motion.stop();
      gone.run();
    } else if (evening < 1) {
      evening = Math.min(1, part / COMING);
      repaint();
      if (evening >= 1) motion.setDelay(66);                 // from now on only the heroes move, as in the main menu
    } else if (!SoftUi.resting(this)) {
      motion.setDelay(66);
      ((Cast) free).repaintHeroes();
    }
  }

  private void moveClouds() {
    if (evening < 1 || PlayerMenuPage.still() || SoftUi.resting(this)) return;
    repaint(Savanna.cloudArea(getWidth(), getHeight()));
  }

  private static double glide(double value, double from, double to) {
    double at = Math.max(0, Math.min(1, (value - from) / (to - from)));
    return at * at * (3 - 2 * at);
  }

  @Override protected void paintComponent(Graphics graphics) {
    Graphics2D g = MenuStyle.smooth(graphics);
    double drift = PlayerMenuPage.still() ? 0 : (System.nanoTime() - opened) / 1_000_000_000.0 * 1.6;
    double sky = glide(evening, 0, .8);
    if (sky < 1) Savanna.paint(g, getWidth(), getHeight(), drift, Theme.isDarkMode() ? Savanna.Time.MIDNIGHT : Savanna.Time.MORNING);
    if (sky > 0) {
      g.setComposite(AlphaComposite.SrcOver.derive((float) sky));
      Savanna.paint(g, getWidth(), getHeight(), drift, Savanna.Time.deluxe());
    }
    g.dispose();
  }

  /** The cheetah and the heroes: first as in the main menu, then as two teams that face each other. */
  private final class Cast extends JComponent {
    private static final double WIDTH = 1030, HEIGHT = 312, HOP = 14;
    private static final double[] MENU = {425, 592, 762, 925};

    Cast() {
      setPreferredSize(new Dimension(420, 200));
      setMinimumSize(new Dimension(200, 120));
    }

    private double unit() { return Math.min(1.15, Math.min(getWidth() / WIDTH, getHeight() / HEIGHT)); }

    void repaintHeroes() {
      int height = (int) Math.ceil(HEIGHT * unit()) + 2, width = (int) Math.ceil(WIDTH * unit()) + 4;
      repaint((getWidth() - width) / 2, getHeight() - height, width, height);
    }

    @Override protected void paintComponent(Graphics graphics) {
      double unit = unit();
      if (unit <= 0) return;
      Graphics2D g = MenuStyle.smooth(graphics);
      g.translate((getWidth() - WIDTH * unit) / 2, getHeight() - HEIGHT * unit);
      g.scale(unit, unit);
      double pixel = g.getTransform().getScaleY(), way = glide(evening, .12, .82), floor = HEIGHT - 8, middle = WIDTH / 2;
      boolean walking = way > 0 && way < 1, still = PlayerMenuPage.still();
      double time = still ? 0 : (System.nanoTime() - opened) / 1_000_000_000.0;
      double x = 180 + (middle - 180) * way, wide = 349 - 59 * way, y = floor - 128 * wide / 349;
      for (int i : new int[] {3, 2}) if (way > .5) hero(g, i, way, walking, time, floor, pixel);
      if (walking) {
        Graphics2D d = (Graphics2D) g.create();
        d.translate(x, 0);
        if (gone != null) d.scale(-1, 1);
        CheetahArt.paintWalking(d, 0, y - 4 * Math.abs(Math.sin(time * 11)), wide, (int) (time * 9));
        d.dispose();
      } else if (!still && way >= 1 && time % 4.2 > 4.05) CheetahArt.paintAsleep(g, x, y, wide);        // it blinks
      else CheetahArt.paint(g, x, y - whole(2.5 * (1 + Math.sin(time * 2.2)), pixel), wide);
      for (int i : new int[] {3, 2, 0, 1}) if (way <= .5 || i < 2) hero(g, i, way, walking, time, floor, pixel);
      double words = glide(evening, .82, 1);
      if (words > 0) {
        g.setComposite(AlphaComposite.SrcOver.derive((float) words));
        flag(g, 1, middle - 359, PlayerColor.RED, PlayerColor.YELLOW);
        flag(g, 2, middle + 359, PlayerColor.GREEN, PlayerColor.BLUE);
      }
      g.dispose();
    }

    private void hero(Graphics2D g, int i, double way, boolean walking, double time, double floor, double pixel) {
      double x = MENU[i] + (WIDTH / 2 + PLACES[i] - MENU[i]) * way, feet = floor - BEHIND[i] * way;
      double beat = ((time - i * .3) % 3.6 + 3.6) % 3.6 / .52, hop = walking ? 18 * Math.abs(Math.sin(time * 10 + i)) : time > 0 && beat < 1 ? HOP * Math.sin(Math.PI * beat) : 0;
      g.setColor(new Color(6, 14, 40, 80));
      g.fill(new Ellipse2D.Double(x - 56, feet - 15, 104, 15));
      Graphics2D d = (Graphics2D) g.create();
      d.translate(x, feet - 89 - whole(hop, pixel));
      boolean right = PLACES[i] > 0, back = gone != null;
      if (walking ? right == back : right) d.scale(-1, 1);          // they look where they go, and then at the other team
      BoardPanel.paintHero(d, HEROES[i], Theme.player(COLORS[i]), 0, 0, 122, false);
      d.dispose();
    }

    private static double whole(double move, double pixel) { return Math.round(move * pixel) / pixel; }

    /** The name of a team above its two heroes, in their two colours; the letters keep a dark edge on every colour. */
    private void flag(Graphics2D g, int team, double x, PlayerColor left, PlayerColor right) {
      String name = TeamBoard.team(team, "");
      double size = 30, text = GameTitle.font(size).getStringBounds(name, g.getFontRenderContext()).getWidth(), w = text + 54, h = 46, y = 58;
      Shape shape = new RoundRectangle2D.Double(x - w / 2, y, w, h, 23, 23);
      g.setPaint(new GradientPaint((float) (x - w / 2), 0, Theme.player(left), (float) (x + w / 2), 0, Theme.player(right)));
      g.fill(shape);
      g.setStroke(new BasicStroke(4));
      g.setColor(Theme.Tone.OUTLINE.color());
      g.draw(shape);
      GameTitle.paint(g, name, size, x - text / 2, y + 33);
    }
  }
}
