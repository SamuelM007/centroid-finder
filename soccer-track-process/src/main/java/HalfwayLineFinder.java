import java.awt.image.BufferedImage;

/**
 * Finds the halfway line in a frame of a broadcast soccer video.
 *
 * The halfway line is the only white line that runs (almost) straight from the top of the
 * field to the bottom. The goal lines and penalty box lines are much more slanted from the
 * main camera angle, and the touchlines are horizontal.
 *
 * Every possible near-vertical line is tried, and the one with the most white pixels along it wins.
 * The white pixels come from the binary image made by the original DistanceImageBinarizer.
 */
public class HalfwayLineFinder {
    // Only look at every 4th field row and every 4th x position, to keep it fast
    private static final int ROW_STEP = 4;
    private static final int X_STEP = 4;
    // A white pixel this many pixels left or right of the line still counts as on the line
    private static final int LINE_HALF_WIDTH = 3;
    // How far the bottom of the line can be shifted from the top, as a fraction of the field height
    private static final double MAX_TILT = 0.35;
    // At least this fraction of the checked rows must be white on the line (players block some of it)
    private static final double MIN_COVERAGE = 0.6;
    // The field must be at least this many rows tall to look for a line
    private static final int MIN_FIELD_HEIGHT = 100;

    /**
     * @param binary    the binarized frame (1 = white, 0 = not white)
     * @param fieldRows which rows are field, from FieldMask.findFieldRows
     * @return the halfway line, or null if it is not in the frame
     */
    public HalfwayLine findLine(int[][] binary, boolean[] fieldRows) {
        int height = binary.length;
        int width = binary[0].length;

        int fieldTop = -1;
        int fieldBottom = -1;
        for (int y = 0; y < height; y++) {
            if (fieldRows[y]) {
                if (fieldTop == -1) {
                    fieldTop = y;
                }
                fieldBottom = y;
            }
        }
        if (fieldTop == -1 || fieldBottom - fieldTop < MIN_FIELD_HEIGHT) {
            return null;
        }

        // The field rows we check
        int rowCount = 0;
        for (int y = fieldTop; y <= fieldBottom; y += ROW_STEP) {
            if (fieldRows[y]) {
                rowCount++;
            }
        }
        int[] rows = new int[rowCount];
        int index = 0;
        for (int y = fieldTop; y <= fieldBottom; y += ROW_STEP) {
            if (fieldRows[y]) {
                rows[index] = y;
                index++;
            }
        }

        // For each checked row, mark the x positions that have a white pixel close by
        boolean[][] nearWhite = new boolean[rowCount][width];
        for (int i = 0; i < rowCount; i++) {
            int[] row = binary[rows[i]];
            for (int x = 0; x < width; x++) {
                if (row[x] == 1) {
                    int start = Math.max(0, x - LINE_HALF_WIDTH);
                    int end = Math.min(width - 1, x + LINE_HALF_WIDTH);
                    for (int near = start; near <= end; near++) {
                        nearWhite[i][near] = true;
                    }
                }
            }
        }

        int fieldHeight = fieldBottom - fieldTop;
        int maxShift = (int) (fieldHeight * MAX_TILT);
        int maxMisses = (int) (rowCount * (1 - MIN_COVERAGE));

        int bestHits = -1;
        HalfwayLine best = null;

        for (int xTop = 0; xTop < width; xTop += X_STEP) {
            int bottomStart = Math.max(0, xTop - maxShift);
            int bottomEnd = Math.min(width - 1, xTop + maxShift);

            for (int xBottom = bottomStart; xBottom <= bottomEnd; xBottom += X_STEP) {
                int hits = 0;
                int misses = 0;

                for (int i = 0; i < rowCount; i++) {
                    int x = xTop + (xBottom - xTop) * (rows[i] - fieldTop) / fieldHeight;
                    if (nearWhite[i][x]) {
                        hits++;
                    } else {
                        misses++;
                        // Stop early once this line can't be the halfway line
                        if (misses > maxMisses) {
                            break;
                        }
                    }
                }

                if (misses <= maxMisses && hits > bestHits) {
                    bestHits = hits;
                    best = new HalfwayLine(xTop, fieldTop, xBottom, fieldBottom);
                }
            }
        }

        return best;
    }
}
