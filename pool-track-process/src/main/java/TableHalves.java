import java.awt.image.BufferedImage;
import java.util.Arrays;

/**
 * Helper for the pool tracker: works out which half of the table a point is in.
 *
 * The table is split across its middle (the line between the two middle pockets), into the
 * TOP half and the BOTTOM half as seen in the video. The camera looks down the table at an
 * angle, so the far end looks narrower and the middle of the table is not halfway down the
 * screen. The middle is found from the felt instead: the felt's width at its top and bottom
 * edges tells how much the far end is shrunk, and the real middle of the table is where the
 * felt's width is the harmonic mean of those two widths.
 *
 * The camera is expected not to move, so the middle line is found once, from the first frame.
 */
public class TableHalves {
    // A row counts as part of the table when at least this fraction of it (between its first and
    // last felt pixel) is felt
    private static final double MIN_FELT_FILL = 0.5;
    // How many rows at the top and bottom edges are used to measure the felt's width
    private static final int EDGE_ROWS = 10;

    private final int middleY;

    /**
     * @param firstFrame the first frame of the video
     */
    public TableHalves(BufferedImage firstFrame) {
        int height = firstFrame.getHeight();
        int width = firstFrame.getWidth();

        // Width of the felt on every row, or 0 if the row isn't part of the table
        int[] feltWidth = new int[height];
        for (int y = 0; y < height; y++) {
            int left = -1;
            int right = -1;
            int count = 0;
            for (int x = 0; x < width; x++) {
                if (FeltFilter.isFelt(firstFrame.getRGB(x, y))) {
                    if (left == -1) {
                        left = x;
                    }
                    right = x;
                    count++;
                }
            }
            if (left != -1 && count >= (right - left + 1) * MIN_FELT_FILL) {
                feltWidth[y] = right - left + 1;
            }
        }

        int top = -1;
        int bottom = -1;
        for (int y = 0; y < height; y++) {
            if (feltWidth[y] > 0) {
                if (top == -1) {
                    top = y;
                }
                bottom = y;
            }
        }

        if (top == -1 || bottom - top < 2 * EDGE_ROWS) {
            // No table found, so there is no middle line
            middleY = -1;
            return;
        }

        double topWidth = medianWidth(feltWidth, top, top + EDGE_ROWS);
        double bottomWidth = medianWidth(feltWidth, bottom - EDGE_ROWS, bottom);
        double topY = top + EDGE_ROWS / 2.0;
        double bottomY = bottom - EDGE_ROWS / 2.0;

        if (topWidth == bottomWidth) {
            middleY = (int) Math.round((topY + bottomY) / 2);
        } else {
            // Width on screen shrinks with distance, and screen y changes in step with width,
            // so the real middle of the table is at the harmonic mean of the two widths
            double middleWidth = 2 * topWidth * bottomWidth / (topWidth + bottomWidth);
            middleY = (int) Math.round(topY + (middleWidth - topWidth) * (bottomY - topY) / (bottomWidth - topWidth));
        }
    }

    /**
     * @return the screen y of the line across the middle of the table, or -1 if no table was found
     */
    public int getMiddleY() {
        return middleY;
    }

    /**
     * @param point a centroid, or (-1, -1) for nothing found
     * @return "TOP" or "BOTTOM" for the half of the table the point is in, or "UNKNOWN"
     *         if there is no point or no table
     */
    public String sideOf(Coordinate point) {
        if (middleY == -1 || (point.x() == -1 && point.y() == -1)) {
            return "UNKNOWN";
        }
        return point.y() < middleY ? "TOP" : "BOTTOM";
    }

    /**
     * The median felt width over the rows from start to end (inclusive), skipping rows with no felt.
     */
    private static double medianWidth(int[] feltWidth, int start, int end) {
        int[] widths = Arrays.stream(feltWidth, start, end + 1).filter(w -> w > 0).sorted().toArray();
        if (widths.length == 0) {
            return 0;
        }
        return widths[widths.length / 2];
    }
}
