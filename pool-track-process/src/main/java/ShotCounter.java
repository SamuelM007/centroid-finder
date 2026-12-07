import java.awt.image.BufferedImage;

/**
 * Helper for the pool tracker: counts how many shots are played (how many times the cue ball
 * is struck and rolls to a new spot).
 *
 * The cue ball is "resting" when it has stayed in the same spot for REST_FRAMES frames in a row.
 * A shot is counted when it comes to rest in a new spot, at least a ball width away from the last
 * one.
 *
 * The tracker sometimes jumps onto the player's white shirt cuff or hand and can sit there long
 * enough to look like a rest. So before a new spot is accepted:
 * - it must look like a ball on its own (a cuff or hand has a lot of the color around it)
 * - the old spot is checked: if the cue ball's color is still there, the ball never left
 *
 * A shot is counted when the cue ball stops, not when it's struck.
 */
public class ShotCounter {
    // Snooker ball diameter / table width (52.5 mm / 1778 mm)
    private static final double BALL_TO_TABLE_WIDTH = 0.0295;
    // The cue ball must stay in the same spot this many frames in a row to be resting (1 second at 30 fps)
    private static final int REST_FRAMES = 30;
    // While resting, the centroid can wobble this many pixels
    private static final double REST_WOBBLE = 3;
    // The ball is still in its old spot if at least this fraction of a ball's area matches the cue ball's color
    private static final double STILL_THERE_FRACTION = 0.03;
    // A resting spot is only a ball if, out to this many ball widths around it, there are fewer than
    // MAX_AROUND_FRACTION as many matching pixels as in the ball itself
    private static final double LONE_BALL_WIDTHS = 1.5;
    private static final double MAX_AROUND_FRACTION = 0.5;

    private final ColorDistanceFinder distanceFinder;
    private final int targetColor;
    private final int threshold;

    // The felt's width on every row (0 if the row isn't part of the table)
    private final int[] feltWidth;

    // The last REST_FRAMES positions (oldest first)
    private final Coordinate[] positions = new Coordinate[REST_FRAMES];
    private int positionsSeen = 0;

    // Where the cue ball last came to rest, or null before the first rest
    private Coordinate restSpot = null;
    private int shots = 0;

    /**
     * @param firstFrame     the first frame of the video, used to find the table's width on each row
     * @param distanceFinder the original ColorDistanceFinder
     * @param targetColor    the cue ball's color
     * @param threshold      the binarization threshold
     */
    public ShotCounter(BufferedImage firstFrame, ColorDistanceFinder distanceFinder, int targetColor, int threshold) {
        this.distanceFinder = distanceFinder;
        this.targetColor = targetColor;
        this.threshold = threshold;

        feltWidth = new int[firstFrame.getHeight()];
        for (int y = 0; y < firstFrame.getHeight(); y++) {
            int left = -1;
            int right = -1;
            int count = 0;
            for (int x = 0; x < firstFrame.getWidth(); x++) {
                if (FeltFilter.isFelt(firstFrame.getRGB(x, y))) {
                    if (left == -1) {
                        left = x;
                    }
                    right = x;
                    count++;
                }
            }
            if (left != -1 && count >= (right - left + 1) / 2) {
                feltWidth[y] = right - left;
            }
        }
    }

    /**
     * Adds the next frame and returns the number of shots so far.
     *
     * @param image    the frame
     * @param centroid the cue ball's centroid in this frame, or (-1, -1) if it wasn't found
     * @return how many shots have been played so far
     */
    public int update(BufferedImage image, Coordinate centroid) {
        // A missing frame breaks the rest, it has to start over
        if (centroid.x() == -1 && centroid.y() == -1) {
            positionsSeen = 0;
            return shots;
        }

        // Shift the history along by one and add this position
        for (int i = 0; i < positions.length - 1; i++) {
            positions[i] = positions[i + 1];
        }
        positions[positions.length - 1] = centroid;
        positionsSeen++;

        if (positionsSeen < REST_FRAMES || !isResting(centroid)) {
            return shots;
        }

        if (!isLoneBall(image, centroid, ballWidthAt(centroid.y()))) {
            return shots;
        }

        if (restSpot == null) {
            restSpot = centroid;
            return shots;
        }

        double ballWidth = ballWidthAt(restSpot.y());
        double moved = Math.hypot(centroid.x() - restSpot.x(), centroid.y() - restSpot.y());
        if (moved >= ballWidth && !ballStillAt(image, restSpot, ballWidth)) {
            shots++;
            restSpot = centroid;
        }
        return shots;
    }

    /**
     * True if every one of the last REST_FRAMES positions is within REST_WOBBLE pixels of this one.
     */
    private boolean isResting(Coordinate centroid) {
        for (Coordinate position : positions) {
            if (Math.hypot(position.x() - centroid.x(), position.y() - centroid.y()) > REST_WOBBLE) {
                return false;
            }
        }
        return true;
    }

    /**
     * True if the cue ball's color is still at the spot, meaning the ball never left it.
     */
    private boolean ballStillAt(BufferedImage image, Coordinate spot, double ballWidth) {
        double ballArea = Math.PI * ballWidth * ballWidth / 4;
        return countMatching(image, spot, 0, ballWidth / 2) >= ballArea * STILL_THERE_FRACTION;
    }

    /**
     * True if the spot looks like a ball on its own: the cue ball's color is there, and there is
     * much less of it around the spot (out to LONE_BALL_WIDTHS ball widths) than in it. A shirt cuff
     * or hand is a lot bigger than a ball, so most of its matching pixels are around the spot.
     */
    private boolean isLoneBall(BufferedImage image, Coordinate spot, double ballWidth) {
        int inside = countMatching(image, spot, 0, ballWidth / 2);
        int around = countMatching(image, spot, ballWidth / 2, ballWidth * LONE_BALL_WIDTHS);
        return inside > 0 && around < inside * MAX_AROUND_FRACTION;
    }

    /**
     * Counts the pixels matching the cue ball's color between two distances from the spot.
     */
    private int countMatching(BufferedImage image, Coordinate spot, double from, double to) {
        int box = (int) Math.ceil(to);
        int count = 0;

        for (int y = Math.max(0, spot.y() - box); y <= Math.min(image.getHeight() - 1, spot.y() + box); y++) {
            for (int x = Math.max(0, spot.x() - box); x <= Math.min(image.getWidth() - 1, spot.x() + box); x++) {
                double distance = Math.hypot(x - spot.x(), y - spot.y());
                if (distance < from || distance > to) {
                    continue;
                }
                if (distanceFinder.distance(image.getRGB(x, y) & 0xFFFFFF, targetColor) < threshold) {
                    count++;
                }
            }
        }
        return count;
    }

    /**
     * How wide a ball is, in pixels, on this row (a snooker ball is about 3% of the table's width).
     */
    private double ballWidthAt(int y) {
        if (y < 0 || y >= feltWidth.length) {
            return 0;
        }
        return feltWidth[y] * BALL_TO_TABLE_WIDTH;
    }
}
