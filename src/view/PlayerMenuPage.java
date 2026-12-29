package view;

import static view.Theme.Tone.*;

import model.PlayerColor;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;


/** The main menu. After the greeting the story of the cheetah plays behind its buttons from time to time. */
final class PlayerMenuPage extends MenuStyle.Page {
    PlayerMenuPage(Runnable play, Runnable history, Runnable login, Runnable rules, Runnable exit) {
        super(new BorderLayout(0, 12));
        setBorder(new EmptyBorder(20, 32, 20, 32));
        JPanel top = UiKit.transparent(new BorderLayout(12, 0));
        top.add(new GameTitle(), BorderLayout.LINE_START);
        JPanel admin = UiKit.transparent(new BorderLayout());
        admin.add(MenuStyle.button("ADMIN LOGIN", false, login), BorderLayout.NORTH);
        top.add(admin, BorderLayout.LINE_END);
        add(top, BorderLayout.NORTH);

        JPanel card = new MenuCard();
        GridBagConstraints line = new GridBagConstraints();
        line.gridx = 0;
        line.weightx = 1;
        line.fill = GridBagConstraints.HORIZONTAL;
        card.add(centered("LOCAL MULTIPLAYER  /  2–4 PLAYERS", 12, ACCENT), line);
        line.insets = new Insets(5, 0, 0, 0);
        card.add(centered("Race your rivals to Home.", 17, TEXT), line);
        line.insets = new Insets(14, 0, 0, 0);
        line.ipady = 14;
        card.add(MenuStyle.button("NEW GAME", "Choose a board and set up your match", true, play), line);
        line.ipady = 8;
        card.add(MenuStyle.button("LUDO X JACKAROO  •  2 VS 2", false,
                () -> DeluxePage.enter((GameFrame) SwingUtilities.getWindowAncestor(this))), line);
        card.add(MenuStyle.button("GAME HISTORY", false, history), line);
        card.add(new ShopButton(() -> ((GameFrame) SwingUtilities.getWindowAncestor(this)).openShop()), line);
        JPanel side = UiKit.transparent(new GridBagLayout());
        GridBagConstraints middle = new GridBagConstraints();
        middle.weightx = 1;
        middle.fill = GridBagConstraints.HORIZONTAL;
        side.add(card, middle);
        JPanel center = UiKit.transparent(new BorderLayout(18, 0));
        center.add(FitWidthPanel.scroll(side), BorderLayout.LINE_START);
        center.add(artwork, BorderLayout.CENTER);
        add(center, BorderLayout.CENTER);

        JPanel footer = UiKit.transparent(new FlowLayout(FlowLayout.LEADING, 8, 0));
        footer.add(MenuStyle.button("RULES & CONTROLS", false, rules));
        footer.add(MenuStyle.button("EXIT", false, exit));
        add(footer, BorderLayout.SOUTH);

        clouds.setCoalesce(true);
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) == 0) return;
            if (isShowing()) {
                storyAt = System.nanoTime() + REST * 1_000_000L;
                clouds.start();
                story.start();
            } else {
                clouds.stop();
                story.stop();
            }
        });
    }

    private static JLabel centered(String text, int size, Theme.Tone tone) {
        JLabel label = MenuStyle.label(text, size, Font.BOLD, tone);
        label.setHorizontalAlignment(SwingConstants.CENTER);
        return label;
    }

    static boolean still() {
        return FamilySettings.reduced || Accessibility.on(Accessibility.Option.REDUCE_MOTION);
    }

    private final long opened = System.nanoTime();
    private final Timer clouds = new Timer(100, event -> moveClouds());
    private double drift;
    /** How long the usual menu stands between two showings of the story, in milliseconds. */
    static final int REST = 8000;
    private final HeroArtwork artwork = new HeroArtwork();
    private final Timer story = new Timer(50, event -> tellStory());   // 20 frames a second
    private long storyAt;
    private boolean telling;

    private boolean stories;

    /** Starts the story now. From then on it comes back after every {@link #REST}; before that it never plays. */
    void playStory() {
        stories = true;
        storyAt = System.nanoTime();
    }

    /** How long the story has been playing, or -1 while the usual menu is shown. */
    long storyAge() {
        if (!stories) return -1;
        long age = (System.nanoTime() - storyAt) / 1_000_000;
        if (age < 0 || still()) return -1;
        age %= CheetahStory.LENGTH + REST;
        return age < CheetahStory.LENGTH ? age : -1;
    }

    private void tellStory() {
        long age = storyAge();
        if (age < 0 && !telling) return;
        boolean before = telling;
        telling = age >= 0;
        artwork.show(telling ? 1 - CheetahStory.seen(age) : 1);
        drift = drift();
        if (!SoftUi.resting(this) || telling != before) repaint();         // its time goes on, so it stays with its music
    }

    /** The clouds pass slowly behind the title; only their strip of the page is painted again. */
    private void moveClouds() {
        if (still() || telling || SoftUi.resting(this)) return;
        drift = drift();
        repaint(Savanna.cloudArea(getWidth(), getHeight()));
    }

    private double drift() { return (System.nanoTime() - opened) / 1_000_000_000.0 * 1.6; }

    @Override void paintBackground(Graphics2D g) {
        long age = storyAge();
        if (age < 0 || CheetahStory.seen(age) < 1) Savanna.paint(g, getWidth(), getHeight(), drift);
        if (age < 0) return;
        Rectangle beside = SwingUtilities.convertRectangle(artwork.getParent(), artwork.getBounds(), this);
        CheetahStory.paint(g, getWidth(), getHeight(), new Rectangle(beside.x, 0, beside.width, getHeight()), 46, drift, age);
    }

    /**
     * The panel with the main choices: about a third of the page, wider only when its text needs it. On a small screen
     * it gets lower: less empty space and lower buttons, but never so low that a button cuts its own text.
     */
    static final class MenuCard extends UiKit.GlassCard {
        private boolean measuring;

        MenuCard() {
            super(new GridBagLayout() {
                @Override protected GridBagLayoutInfo getLayoutInfo(Container parent, int size) {
                    if (size == PREFERREDSIZE || !((MenuCard) parent).crowded()) return super.getLayoutInfo(parent, PREFERREDSIZE);
                    for (Component child : parent.getComponents())
                        if (child instanceof MenuStyle.MenuButton button) {
                            Dimension least = new Dimension(button.getUI().getMinimumSize(button).width, button.leastHeight());
                            if (!least.equals(button.getMinimumSize())) button.setMinimumSize(least);
                        }
                    return super.getLayoutInfo(parent, size);
                }
            });
            setBorder(new EmptyBorder(18, 26, 26, 26));
        }

        @Override public Dimension getPreferredSize() {
            Dimension size = full();
            Container page = SwingUtilities.getAncestorOfClass(PlayerMenuPage.class, this);
            if (page == null) page = SwingUtilities.getAncestorOfClass(SunsetEntry.class, this);
            int third = page == null ? 0 : Math.min(500, page.getWidth() * 34 / 100);
            return new Dimension(Math.max(size.width, third), crowded() ? super.getMinimumSize().height : size.height);
        }

        /** After the window has grown the width is asked for again too late: the buttons keep their height until then. */
        @Override public Dimension getMinimumSize() { return crowded() ? super.getMinimumSize() : getPreferredSize(); }

        @Override public Insets getInsets() {
            return !measuring && crowded() ? new Insets(12, 26, 16, 26) : super.getInsets();
        }

        /** The size with all the room it would like to have. */
        private Dimension full() {
            boolean before = measuring;
            measuring = true;
            try {
                return super.getPreferredSize();
            } finally {
                measuring = before;
            }
        }

        private boolean crowded() {
            Container view = SwingUtilities.getAncestorOfClass(JViewport.class, this);
            return view != null && view.getHeight() > 0 && view.getHeight() < full().height;
        }
    }

    /** The cheetah and the four heroes on the grass. One after the other the heroes make a small hop. */
    private static final class HeroArtwork extends JComponent {
        private static final PlayerColor[] TEAMS = {
            PlayerColor.GREEN, PlayerColor.RED, PlayerColor.YELLOW, PlayerColor.BLUE
        };
        /** Which hero of {@link BoardPanel} stands at each place: lancer, knight, wizard and archer. */
        private static final int[] HEROES = {3, 0, 1, 2};
        // the row in artwork units: its size, the height of a hop and the middle of each hero
        private static final double WIDTH = 1030, HEIGHT = 312, HOP = 14, HERO = 122;
        private static final double[] PLACES = {425, 592, 762, 925};
        private long start;
        /** 0 while the story plays: its own cheetah and heroes are on the page then. */
        private double shown = 1;
        private final Timer motion = new Timer(66, event -> { if (!still() && shown >= 1 && !SoftUi.resting(this)) repaintHeroes(); });   // 15 frames a second

        HeroArtwork() {
            setPreferredSize(new Dimension(420, 200));
            setMinimumSize(new Dimension(200, 120));
            addHierarchyListener(event -> {
                if ((event.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) == 0) return;
                if (isShowing()) {
                    start = System.nanoTime();
                    motion.start();
                } else {
                    motion.stop();
                }
            });
        }

        void show(double part) { shown = part; }

        private double unit() { return Math.min(1.15, Math.min(getWidth() / WIDTH, getHeight() / HEIGHT)); }

        /** Less work for the computer: only the row of heroes is painted again, not the page above it. */
        void repaintHeroes() {
            double unit = unit();
            int height = (int) Math.ceil(HEIGHT * unit) + 2, width = (int) Math.ceil(WIDTH * unit) + 4;
            repaint((getWidth() - width) / 2, getHeight() - height, width, height);
        }

        @Override protected void paintComponent(Graphics graphics) {
            double unit = unit();
            if (unit <= 0 || shown <= 0) return;
            Graphics2D g = MenuStyle.smooth(graphics);
            if (shown < 1) g.setComposite(AlphaComposite.SrcOver.derive((float) shown));
            g.translate((getWidth() - WIDTH * unit) / 2, getHeight() - HEIGHT * unit);
            g.scale(unit, unit);
            double pixel = g.getTransform().getScaleY();   // screen pixels in one artwork unit
            double time = still() ? 0 : (System.nanoTime() - start) / 1_000_000_000.0;
            double floor = HEIGHT - 8;
            CheetahArt.paint(g, 180, floor - 128 - whole(2.5 * (1 + Math.sin(time * 2.2)), pixel), 349);
            for (int i = 0; i < TEAMS.length; i++) {
                double beat = Math.floorMod((long) ((time - i * .3) * 1000), 3600L) / 520.0;   // a wave, then a rest
                double hop = time > 0 && beat < 1 ? HOP * Math.sin(Math.PI * beat) : 0;
                g.setColor(new Color(6, 14, 40, 80));
                g.fill(new java.awt.geom.Ellipse2D.Double(PLACES[i] - 56, floor - 15, 104, 15));
                BoardPanel.paintHero(g, HEROES[i], Theme.player(TEAMS[i]), PLACES[i], floor - 89 - whole(hop, pixel), HERO, false);
            }
            g.dispose();
        }

        /** Moves in whole screen pixels, so each hero is copied from its cached image. */
        private static double whole(double move, double pixel) { return Math.round(move * pixel) / pixel; }
    }
}
