package view;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Less work for the computer: a drawing that looks the same every time is drawn once and then copied. It is kept in
 * screen pixels for its exact place on the pixel grid, so it is as sharp as a direct drawing at every display scale.
 */
final class KeptPicture {
    /** Asked for once only: a drawing that changes in every frame, like a button that lights up, is never kept. */
    private static final BufferedImage SEEN_ONCE = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
    private static final int MOST = 300;
    /** About 48 MB. A single picture may use a quarter of it. */
    private static final long MOST_PIXELS = 12_000_000;
    private static final Map<List<Object>, BufferedImage> KEPT = new LinkedHashMap<>(64, .75f, true);
    private static long pixels;

    private KeptPicture() {}

    /**
     * Paints what {@code drawing} draws inside {@code bounds}. {@code look} holds everything its look depends on;
     * the place, the display scale and the smoothing are added here.
     */
    static void paint(Graphics2D g, Rectangle bounds, List<?> look, Consumer<Graphics2D> drawing) {
        AffineTransform at = g.getTransform();
        double scale = at.getScaleX();
        boolean plain = scale > 0 && scale == at.getScaleY() && at.getShearX() == 0 && at.getShearY() == 0
                && AlphaComposite.SrcOver.equals(g.getComposite());
        double x = at.getTranslateX() + bounds.x * scale, y = at.getTranslateY() + bounds.y * scale;
        int left = (int) Math.floor(x), top = (int) Math.floor(y);
        double wide = Math.ceil(bounds.width * scale) + 1, high = Math.ceil(bounds.height * scale) + 1;
        if (!plain || bounds.isEmpty() || wide * high > MOST_PIXELS / 4.0) {
            direct(g, drawing);
            return;
        }
        BufferedImage picture = find(List.of(look, bounds.width, bounds.height, scale, x - left, y - top,
                String.valueOf(g.getRenderingHint(RenderingHints.KEY_ANTIALIASING)),
                String.valueOf(g.getRenderingHint(RenderingHints.KEY_STROKE_CONTROL))), () -> {
                    BufferedImage image = new BufferedImage((int) wide, (int) high, BufferedImage.TYPE_INT_ARGB);
                    Graphics2D into = image.createGraphics();
                    into.setRenderingHints(g.getRenderingHints());
                    into.translate(-left, -top);
                    into.transform(at);                                    // same pixel grid as painting on the screen
                    drawing.accept(into);
                    into.dispose();
                    return image;
                });
        if (picture == SEEN_ONCE) {
            direct(g, drawing);
            return;
        }
        Graphics2D screen = (Graphics2D) g.create();
        screen.setTransform(new AffineTransform());
        screen.drawImage(picture, left, top, null);
        screen.dispose();
    }

    /**
     * A drawing that moves: its corner (x, y) goes to the nearest screen pixel, so the same picture is copied at every
     * step. {@code drawing} draws from (0, 0) in the units of {@code g}, inside {@code width} and {@code height}.
     */
    static void paintMoving(Graphics2D g, double x, double y, double width, double height, List<?> look, Consumer<Graphics2D> drawing) {
        AffineTransform at = g.getTransform();
        double scale = at.getScaleX();
        Graphics2D own = (Graphics2D) g.create();
        if (scale > 0 && scale == at.getScaleY() && at.getShearX() == 0 && at.getShearY() == 0) {
            own.setTransform(AffineTransform.getTranslateInstance(
                    Math.round(at.getTranslateX() + x * scale), Math.round(at.getTranslateY() + y * scale)));
            Rectangle all = new Rectangle(-2, -2, (int) Math.ceil(width * scale) + 4, (int) Math.ceil(height * scale) + 4);
            paint(own, all, List.of(look, scale), picture -> {
                picture.scale(scale, scale);
                drawing.accept(picture);
            });
        } else {
            own.translate(x, y);
            drawing.accept(own);
        }
        own.dispose();
    }

    private static void direct(Graphics2D g, Consumer<Graphics2D> drawing) {
        Graphics2D own = (Graphics2D) g.create();
        drawing.accept(own);
        own.dispose();
    }

    private static synchronized BufferedImage find(List<Object> key, java.util.function.Supplier<BufferedImage> draw) {
        BufferedImage found = KEPT.get(key);
        if (found != null && found != SEEN_ONCE) return found;
        BufferedImage next = found == null ? SEEN_ONCE : draw.get();
        KEPT.put(key, next);
        if (found != null) pixels += size(next);
        for (Iterator<BufferedImage> oldest = KEPT.values().iterator(); KEPT.size() > MOST || pixels > MOST_PIXELS;) {
            BufferedImage gone = oldest.next();
            oldest.remove();
            if (gone != SEEN_ONCE) pixels -= size(gone);
        }
        return next;
    }

    private static long size(BufferedImage picture) { return (long) picture.getWidth() * picture.getHeight(); }
}
