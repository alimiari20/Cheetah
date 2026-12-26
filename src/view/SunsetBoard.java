package view;

import java.awt.Shape;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;

/**
 * Where the squares of the wooden board of the 2 vs 2 match are. The board is a picture seen a little from the front, so
 * its far edge is shorter and its far rows are lower. Places on the board are counted in squares from its top-left corner.
 *
 * @param x where the picture starts in the panel
 * @param y where the picture starts in the panel
 * @param scale the size of the picture, 1 for the size at which it was measured
 * @param cheetah the size of the cheetah beside the board, 0 when there is no room for it
 */
record SunsetBoard(double x, double y, double scale, double cheetah) {
  private static final double SQUARES = 15;
  /** The squares in the picture: the middle, the first and last row, and half the width of the far and of the near edge. */
  private static final double MIDDLE = 619.95, TOP = 118.03, BOTTOM = 658.07, FAR = 277.13, NEAR = 313.44;
  /** The part of the picture that has to fit into the panel. */
  private static final double FRAME_LEFT = 258, FRAME_WIDTH = 727, FIRST_ROW = 92, HEIGHT = 592;
  static final double CHEETAH_WIDTH = 224, CHEETAH_FOOT = 352;

  static SunsetBoard fit(int width, int height) {
    double scale = Math.max(.05, Math.min(height / HEIGHT, (width - 12) / (FRAME_WIDTH + 14)));
    double free = width - FRAME_WIDTH * scale;
    double cheetah = Math.min(1, (free - 16) / (CHEETAH_WIDTH * scale));
    if (cheetah < .5) cheetah = 0;
    double beside = cheetah * CHEETAH_WIDTH * scale;
    return new SunsetBoard(
        (free + beside) / 2 - FRAME_LEFT * scale, (height - HEIGHT * scale) / 2 - FIRST_ROW * scale, scale, cheetah);
  }

  /** The place of a point of the picture in the panel. */
  Point2D picture(double px, double py) {
    return new Point2D.Double(x + px * scale, y + py * scale);
  }

  /** The point in the middle of the cheetah, or at the left edge of the board when there is no cheetah. */
  double cheetahMiddle() {
    return x + (FRAME_LEFT - cheetah * CHEETAH_WIDTH / 2) * scale;
  }

  double cheetahLeft() {
    return x + (FRAME_LEFT - cheetah * CHEETAH_WIDTH) * scale;
  }

  private static double depth(double row) {
    return NEAR + (FAR - NEAR) * row / SQUARES;
  }

  /** The width of one square in this row. */
  double unit(double row) {
    return FAR * NEAR / depth(row) * 2 / SQUARES * scale;
  }

  Point2D at(double column, double row) {
    return new Point2D.Double(
        x + MIDDLE * scale + (column - SQUARES / 2) * unit(row),
        y + (TOP + (BOTTOM - TOP) * row / SQUARES * FAR / depth(row)) * scale);
  }

  Shape area(double left, double top, double right, double bottom) {
    Path2D area = new Path2D.Double();
    double[][] corners = {{left, top}, {right, top}, {right, bottom}, {left, bottom}};
    for (double[] corner : corners) {
      Point2D point = at(corner[0], corner[1]);
      if (corner == corners[0]) area.moveTo(point.getX(), point.getY());
      else area.lineTo(point.getX(), point.getY());
    }
    area.closePath();
    return area;
  }
}
