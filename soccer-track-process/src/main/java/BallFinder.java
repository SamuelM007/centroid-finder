import java.awt.image.BufferedImage;
import java.util.List;

/**
 * Picks the ball out of the white groups found by the original DfsBinaryGroupFinder.
 *
 * The original CentroidTracker uses the largest group, but with a white ball the largest
 * white group is usually a field line or a white jersey. Instead, a group is a ball
 * candidate when it is:
 * - ball sized (between minSize and maxSize pixels)
 * - round, so it fits in a small box around its centroid (lines don't)
 * - on its own, with little other white around it (jerseys and lines aren't)
 * - surrounded by grass (white socks, shorts and numbers are surrounded by the player instead)
 *
 * When there is more than one candidate, the one closest to the last ball position wins.
 */
public class BallFinder {
    // How far (pixels) the ball can move between frames and still be counted as the same ball
    private static final double MAX_JUMP = 150;
    // After this many frames without finding the ball, forget where it was
    private static final int MAX_MISSED_FRAMES = 25;
    // At least this fraction of the pixels around the ball must be grass
    private static final double MIN_GRASS_AROUND = 0.7;

    private final int minSize;
    private final int maxSize;
    private Coordinate lastBall = null;
    private int missedFrames = 0;

    /**
     * @param minSize smallest group size (pixels) that can be the ball
     * @param maxSize largest group size (pixels) that can be the ball
     */
    public BallFinder(int minSize, int maxSize) {
        this.minSize = minSize;
        this.maxSize = maxSize;
    }

    /**
     * @param image     the original frame
     * @param binary    the binarized frame (1 = ball color, 0 = not)
     * @param groups    the groups found in the binarized frame
     * @param fieldRows which rows are field, from FieldMask.findFieldRows
     * @return the ball's centroid, or (-1, -1) if the ball wasn't found
     */
    public Coordinate findBall(BufferedImage image, int[][] binary, List<Group> groups, boolean[] fieldRows) {
        Coordinate best = null;
        double bestScore = Double.MAX_VALUE;

        for (Group group : groups) {
            Coordinate centroid = group.centroid();
            if (group.size() < minSize || group.size() > maxSize) {
                continue;
            }
            if (!fieldRows[centroid.y()]) {
                continue;
            }
            if (!isRoundAndAlone(binary, group)) {
                continue;
            }
            if (grassAround(image, group) < MIN_GRASS_AROUND) {
                continue;
            }

            double score;
            if (lastBall != null) {
                // Closest to where the ball was last frame
                score = Math.hypot(centroid.x() - lastBall.x(), centroid.y() - lastBall.y());
                if (score > MAX_JUMP) {
                    continue;
                }
            } else {
                // No last position yet, so take the biggest candidate
                score = -group.size();
            }

            if (score < bestScore) {
                bestScore = score;
                best = centroid;
            }
        }

        if (best == null) {
            missedFrames++;
            if (missedFrames > MAX_MISSED_FRAMES) {
                lastBall = null;
            }
            return new Coordinate(-1, -1);
        }

        lastBall = best;
        missedFrames = 0;
        return best;
    }

    /**
     * Checks that the group fits in a small box around its centroid (round)
     * and that there is not much other white just outside that box (alone).
     */
    private boolean isRoundAndAlone(int[][] binary, Group group) {
        int size = group.size();
        double radius = Math.sqrt(size / Math.PI);

        int innerHalf = (int) Math.ceil(radius * 1.5) + 1;
        int outerHalf = (int) Math.ceil(radius * 3) + 2;

        int inner = countWhite(binary, group.centroid(), innerHalf);
        int outer = countWhite(binary, group.centroid(), outerHalf);

        boolean round = inner >= size * 0.9 && inner <= size * 1.3;
        boolean alone = outer - inner <= size * 0.3;
        return round && alone;
    }

    /**
     * Returns the fraction of grass pixels in the ring just outside the group.
     */
    private double grassAround(BufferedImage image, Group group) {
        double radius = Math.sqrt(group.size() / Math.PI);
        int innerHalf = (int) Math.ceil(radius * 1.5) + 1;
        int outerHalf = (int) Math.ceil(radius * 3) + 2;
        Coordinate center = group.centroid();

        int grass = 0;
        int total = 0;
        for (int y = center.y() - outerHalf; y <= center.y() + outerHalf; y++) {
            for (int x = center.x() - outerHalf; x <= center.x() + outerHalf; x++) {
                boolean insideInner = Math.abs(y - center.y()) <= innerHalf && Math.abs(x - center.x()) <= innerHalf;
                boolean outsideImage = y < 0 || x < 0 || y >= image.getHeight() || x >= image.getWidth();
                if (insideInner || outsideImage) {
                    continue;
                }
                total++;
                if (FieldMask.isGreen(image.getRGB(x, y))) {
                    grass++;
                }
            }
        }

        if (total == 0) {
            return 0;
        }
        return (double) grass / total;
    }

    /**
     * Counts the white pixels in a square box centered on the given point.
     */
    private int countWhite(int[][] binary, Coordinate center, int half) {
        int count = 0;
        int startY = Math.max(0, center.y() - half);
        int endY = Math.min(binary.length - 1, center.y() + half);
        int startX = Math.max(0, center.x() - half);
        int endX = Math.min(binary[0].length - 1, center.x() + half);

        for (int y = startY; y <= endY; y++) {
            for (int x = startX; x <= endX; x++) {
                count += binary[y][x];
            }
        }
        return count;
    }
}
