import java.awt.image.BufferedImage;

/**
 * Helper for the pool tracker: counts how many times the cue ball hits another ball.
 *
 * A hit is counted when all of these are true:
 * - the cue ball was moving fast and in a straight line for the frames before (so a ball being
 *   lined up, or the tracker jumping onto the cue stick, doesn't count)
 * - right after, it changes direction or slows down sharply
 * - it isn't next to a cushion (bouncing off a cushion also changes direction)
 * - another ball is touching it: there are ball-colored pixels (not felt, not shadow, not the
 *   cue ball's own color) within reach of it
 *
 * The cue ball's size isn't measured from the video; a snooker ball is about 3% of the table's
 * width, so its size is worked out from how wide the felt is at the cue ball's row.
 *
 * To tell whether the ball changed direction, it needs to see a few frames after the hit, so a
 * hit is counted HITS_DELAY frames after it happens.
 */
public class CollisionCounter {
    // Snooker ball diameter / table width (52.5 mm / 1778 mm)
    private static final double BALL_TO_TABLE_WIDTH = 0.0295;
    // Frames before the hit used to measure the cue ball's speed and direction
    private static final int FRAMES_BEFORE = 7;
    // Frames after the hit used to see if it changed direction or slowed down
    private static final int FRAMES_AFTER = 3;
    // The cue ball has to be moving at least this many pixels per frame before a hit
    private static final double MIN_SPEED = 6;
    // A direction change of at least this many degrees counts
    private static final double MIN_TURN_DEGREES = 20;
    // Or slowing down to this fraction of the speed (or less) counts
    private static final double MAX_SPEED_KEPT = 0.6;
    // Before the hit, the first and second half of the path must point within this many degrees
    private static final double MAX_WOBBLE_DEGREES = 25;
    // After a hit, no new hit is counted for this many frames
    private static final int COOLDOWN_FRAMES = 15;
    // A ball counts as touching when at least this fraction of a ball's area is ball-colored pixels in reach
    private static final double MIN_TOUCH_FRACTION = 0.15;
    // Within this many ball widths of a cushion, a change of direction is a cushion bounce
    private static final double CUSHION_BALL_WIDTHS = 1.5;

    public static final int HITS_DELAY = FRAMES_AFTER;

    private final ColorDistanceFinder distanceFinder;
    private final int targetColor;
    private final int threshold;

    // The felt's left and right edge on every row (-1 if the row isn't part of the table), and its top and bottom rows
    private final int[] feltLeft;
    private final int[] feltRight;
    private int feltTop = -1;
    private int feltBottom = -1;

    // The last FRAMES_BEFORE + FRAMES_AFTER + 1 positions and frames (oldest first)
    private final Coordinate[] positions = new Coordinate[FRAMES_BEFORE + FRAMES_AFTER + 1];
    private final int[][] frames = new int[FRAMES_BEFORE + FRAMES_AFTER + 1][];
    private int width;
    private int height;

    private int framesSeen = 0;
    private int lastHitFrame = -COOLDOWN_FRAMES;
    private int hits = 0;

    /**
     * @param firstFrame     the first frame of the video, used to find the table's edges
     * @param distanceFinder the original ColorDistanceFinder
     * @param targetColor    the cue ball's color (so its own pixels aren't mistaken for another ball)
     * @param threshold      the binarization threshold
     */
    public CollisionCounter(BufferedImage firstFrame, ColorDistanceFinder distanceFinder, int targetColor, int threshold) {
        this.distanceFinder = distanceFinder;
        this.targetColor = targetColor;
        this.threshold = threshold;
        width = firstFrame.getWidth();
        height = firstFrame.getHeight();

        feltLeft = new int[height];
        feltRight = new int[height];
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
            if (left != -1 && count >= (right - left + 1) / 2) {
                feltLeft[y] = left;
                feltRight[y] = right;
                if (feltTop == -1) {
                    feltTop = y;
                }
                feltBottom = y;
            } else {
                feltLeft[y] = -1;
                feltRight[y] = -1;
            }
        }
    }

    /**
     * Adds the next frame and returns the number of hits so far.
     *
     * @param image    the frame
     * @param centroid the cue ball's centroid in this frame, or (-1, -1) if it wasn't found
     * @return how many times the cue ball has hit another ball so far
     */
    public int update(BufferedImage image, Coordinate centroid) {
        // Shift the history along by one and add this frame. The image is copied because
        // VideoFrameReader reuses the same BufferedImage for every frame
        for (int i = 0; i < positions.length - 1; i++) {
            positions[i] = positions[i + 1];
            frames[i] = frames[i + 1];
        }
        positions[positions.length - 1] = centroid;
        frames[frames.length - 1] = image.getRGB(0, 0, width, height, null, 0, width);
        framesSeen++;

        if (framesSeen >= positions.length && isHit()) {
            hits++;
            lastHitFrame = framesSeen - 1 - FRAMES_AFTER;
        }
        return hits;
    }

    /**
     * Checks whether the cue ball hit another ball at the frame FRAMES_AFTER frames ago.
     */
    private boolean isHit() {
        int hitFrame = framesSeen - 1 - FRAMES_AFTER;
        if (hitFrame - lastHitFrame < COOLDOWN_FRAMES) {
            return false;
        }
        for (Coordinate position : positions) {
            if (position == null || (position.x() == -1 && position.y() == -1)) {
                return false;
            }
        }

        Coordinate start = positions[0];
        Coordinate halfway = positions[FRAMES_BEFORE / 2];
        Coordinate at = positions[FRAMES_BEFORE];
        Coordinate after = positions[positions.length - 1];

        // Speed and direction before and after, in pixels per frame
        double beforeX = (at.x() - start.x()) / (double) FRAMES_BEFORE;
        double beforeY = (at.y() - start.y()) / (double) FRAMES_BEFORE;
        double afterX = (after.x() - at.x()) / (double) FRAMES_AFTER;
        double afterY = (after.y() - at.y()) / (double) FRAMES_AFTER;
        double speedBefore = Math.hypot(beforeX, beforeY);
        double speedAfter = Math.hypot(afterX, afterY);
        if (speedBefore < MIN_SPEED) {
            return false;
        }

        // It must have been going in a straight line before
        double wobble = angleBetween(halfway.x() - start.x(), halfway.y() - start.y(), at.x() - halfway.x(), at.y() - halfway.y());
        if (wobble > MAX_WOBBLE_DEGREES) {
            return false;
        }

        // It must turn or slow down sharply
        double turn = speedAfter < 0.3 ? 180 : angleBetween(beforeX, beforeY, afterX, afterY);
        if (turn < MIN_TURN_DEGREES && speedAfter > speedBefore * MAX_SPEED_KEPT) {
            return false;
        }

        if (at.y() < 0 || at.y() >= height || feltLeft[at.y()] == -1) {
            return false;
        }
        double ballWidth = (feltRight[at.y()] - feltLeft[at.y()]) * BALL_TO_TABLE_WIDTH;

        // Not next to a cushion
        int toCushion = Math.min(Math.min(at.x() - feltLeft[at.y()], feltRight[at.y()] - at.x()),
                                 Math.min(at.y() - feltTop, feltBottom - at.y()));
        if (toCushion < CUSHION_BALL_WIDTHS * ballWidth + speedBefore) {
            return false;
        }

        return anotherBallTouching(frames[FRAMES_BEFORE], at, ballWidth, speedBefore);
    }

    /**
     * Checks for another ball touching the cue ball: enough ball-colored pixels between the cue
     * ball's edge and how far it could have moved this frame.
     */
    private boolean anotherBallTouching(int[] frame, Coordinate at, double ballWidth, double speed) {
        double reach = ballWidth / 2 + speed + 4;
        double inner = ballWidth * 0.6;
        int box = (int) Math.ceil(reach);
        int count = 0;

        for (int y = Math.max(0, at.y() - box); y <= Math.min(height - 1, at.y() + box); y++) {
            for (int x = Math.max(0, at.x() - box); x <= Math.min(width - 1, at.x() + box); x++) {
                double distance = Math.hypot(x - at.x(), y - at.y());
                if (distance > reach || distance < inner) {
                    continue;
                }
                if (isBallColored(frame[y * width + x])) {
                    count++;
                }
            }
        }

        double ballArea = Math.PI * ballWidth * ballWidth / 4;
        return count >= ballArea * MIN_TOUCH_FRACTION;
    }

    /**
     * True for a pixel that looks like part of an object ball: not felt, not a shadow on the felt,
     * not the cue ball's own color, and either clearly colored (red, yellow, pink, blue, brown)
     * or very dark (black ball).
     */
    private boolean isBallColored(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;

        boolean greenish = g > r + 10 && g > b + 10;
        if (FeltFilter.isFelt(rgb) || greenish) {
            return false;
        }
        if (distanceFinder.distance(rgb & 0xFFFFFF, targetColor) < threshold) {
            return false;
        }
        int max = Math.max(r, Math.max(g, b));
        int min = Math.min(r, Math.min(g, b));
        return max - min >= 60 || max < 70;
    }

    /**
     * The angle in degrees between two directions.
     */
    private static double angleBetween(double ax, double ay, double bx, double by) {
        double lengths = Math.hypot(ax, ay) * Math.hypot(bx, by);
        if (lengths == 0) {
            return 0;
        }
        double cos = (ax * bx + ay * by) / lengths;
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, cos))));
    }
}
