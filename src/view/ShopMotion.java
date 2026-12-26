package view;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.geom.Rectangle2D;
import java.util.EnumMap;
import java.util.Map;
import model.ShopItem;

/**
 * What moves in the shop and since when. It only decides how the page looks: a purchase is already saved when its
 * paws start to fly. With reduced motion every picture stands still and every change is shown at once.
 */
final class ShopMotion {
    private static final double LONG_AGO = -9;
    private static final int COINS = 10, SPARKS = 34;
    private static final double COIN_GAP = .07, COIN_FLIGHT = .62;
    /** How long the paws fly before the new look belongs to the player on the screen. */
    static final double PAYING = 1.3;

    private final long opened = System.nanoTime();
    private double frozen = Double.NaN;

    private ShopItem hovered, buying, burst, before;
    private double hoveredAt = LONG_AGO, boughtAt = LONG_AGO, burstAt = LONG_AGO, dressedAt = LONG_AGO, jumpedAt = LONG_AGO;
    private double saidAt = LONG_AGO, quickUntil = LONG_AGO;
    private String said;
    private Point from = new Point(), to = new Point();
    private final Map<ShopItem, Double> shaken = new EnumMap<>(ShopItem.class), popped = new EnumMap<>(ShopItem.class);

    boolean still() { return SoftUi.still(); }

    /** Seconds since the page was opened; 0 while everything stands still. */
    double now() { return still() ? 0 : clock(); }
    private double clock() { return Double.isNaN(frozen) ? (System.nanoTime() - opened) / 1e9 : frozen; }
    /** Stops the clock at one moment, so a picture can be compared. */
    void freeze(double seconds) { frozen = seconds; }

    private double part(double since, double length) { return still() ? 1 : SoftUi.part((clock() - since) / length); }
    private double part(Map<ShopItem, Double> since, ShopItem item, double length) {
        return part(since.getOrDefault(item, LONG_AGO), length);
    }

    /** Something moves quickly or across the page, so every picture of it counts. */
    boolean quick() { return clock() < quickUntil; }
    private void hurry(double seconds) { quickUntil = Math.max(quickUntil, clock() + seconds); }

    // ---- a card under the mouse or with the keyboard focus

    void hover(ShopItem item) {
        if (hovered == item) return;
        hovered = item;
        hoveredAt = clock();
        hurry(.3);
    }
    void leave(ShopItem item) { if (hovered == item) hover(null); }
    /** From 0 to 1 while the hero of a chosen card hops; 1 afterwards and 0 for the other cards. */
    double hovered(ShopItem item) { return item == hovered ? part(hoveredAt, .55) : 0; }
    double lift(ShopItem item) { return item == hovered && !still() ? 8 * SoftUi.ease((clock() - hoveredAt) / .16) : 0; }

    void shake(ShopItem item) {
        shaken.put(item, clock());
        hurry(.5);
    }
    double shaking(ShopItem item) {
        double part = part(shaken, item, .4);
        return part < 1 ? Math.sin(part * 30) * 7 * (1 - part) : 0;
    }
    double size(ShopItem item) {
        double part = part(popped, item, .5);
        return part < 1 ? 1 + .05 * Math.sin(part * Math.PI) : 1;
    }

    // ---- the shopkeeper and the hero in the room

    void say(String words, double later) {
        said = words;
        saidAt = clock() + later;
    }
    String words() {
        double age = clock() - saidAt;
        return said != null && age >= 0 && age < 1.7 ? said : null;
    }
    double wordsShown() { return Math.max(.01, still() ? 1 : SoftUi.ease((clock() - saidAt) / .18)); }

    void greet(String words) {
        dressedAt = LONG_AGO;
        jumpedAt = clock();
        say(words, 0);
        hurry(.8);
    }
    double jump() {
        double part = part(jumpedAt, .7);
        return part < 1 ? Math.abs(Math.sin(part * 2 * Math.PI)) * 26 : 0;
    }

    void dress(ShopItem old, ShopItem next, String words) {
        before = old;
        dressedAt = jumpedAt = clock();
        if (next != null) popped.put(next, clock());
        hurry(1);
        say(words, still() ? 0 : .35);
    }
    /** From 0 to 1 while the hero changes its look. */
    double dressing() { return part(dressedAt, .9); }
    ShopItem lookBefore() { return before; }

    // ---- a purchase

    ShopItem buying() { return buying; }
    void pay(ShopItem item, Point wallet, Point card) {
        buying = item;
        from = wallet;
        to = card;
        boughtAt = clock();
        hurry(PAYING + .2);
    }
    boolean paid() { return buying != null && (still() || clock() - boughtAt >= PAYING); }
    void receive(String words) {
        burst = buying;
        buying = null;
        burstAt = jumpedAt = clock();
        popped.put(burst, clock());
        hurry(1.3);
        say(words, 0);
    }
    /** Another player or a closed page: nothing flies any more. */
    void stop() {
        buying = burst = null;
        hurry(.1);
    }

    /** The paws that the wallet still shows while they leave it one after the other. */
    long wallet(long paws) {
        if (buying == null || still()) return paws;
        int gone = (int) Math.min(COINS, Math.floor((clock() - boughtAt) / COIN_GAP) + 1);
        return paws + buying.price - Math.round(buying.price * gone / (double) COINS);
    }

    /** The flying paws and the sparks, over everything else on the page. */
    void paint(Graphics2D g) {
        if (still()) return;
        if (buying != null) for (int k = 0; k < COINS; k++) {
            double part = (clock() - boughtAt - k * COIN_GAP) / COIN_FLIGHT;
            if (part <= 0 || part >= 1) continue;
            double way = part * part * (3 - 2 * part), aim = to.x + (k % 3 - 1) * 26;
            double x = from.x + (aim - from.x) * way;
            double y = from.y + (to.y - from.y) * way - Math.sin(part * Math.PI) * (110 + k % 4 * 34);
            ShopArt.paw(g, x + 2, y + 3, 34, ShopArt.INK);
            ShopArt.paw(g, x, y, 30, ShopArt.GOLD);
        }
        if (burst == null) return;
        double age = clock() - burstAt;
        if (age > 1.1) {
            burst = null;
            return;
        }
        Color[] colors = ShopArt.sparks(burst);
        for (int i = 0; i < SPARKS; i++) {
            double angle = i / (double) SPARKS * 2 * Math.PI + ShopArt.noise(i + burstAt) * .6;
            double speed = 120 + ShopArt.noise(i * 3 + burstAt) * 210, life = .6 + ShopArt.noise(i * 5) * .5;
            if (age > life) continue;
            double x = to.x + Math.cos(angle) * speed * age;
            double y = to.y + (Math.sin(angle) * speed - 90) * age + 330 * age * age;
            double size = (5 + (int) (ShopArt.noise(i * 7) * 6)) * (1 - age / life * .6);
            g.setColor(ShopArt.INK);
            g.fill(new Rectangle2D.Double(x - size / 2 - 1, y - size / 2 - 1, size + 2, size + 2));
            g.setColor(colors[i % colors.length]);
            g.fill(new Rectangle2D.Double(x - size / 2, y - size / 2, size, size));
        }
    }
}
