import java.awt.image.BufferedImage;

/**
 * Helper for the pool tracker: removes matching pixels that are not on the table's felt.
 *
 * The original DistanceImageBinarizer marks every pixel close to the target color, including
 * the scoreboard, the TV logo, the leather around the pockets and players walking past. A ball
 * on the table always has felt on all four sides of it (left, right, above and below), so any
 * matching pixel without felt nearby in all four directions is cleared.
 */
public class FeltFilter {
    // Felt must be found within this many pixels in each direction for a pixel to count as on the table
    private static final int MAX_FELT_DISTANCE = 40;
    // A video counts as showing a pool table when at least this fraction of its first frame is felt
    private static final double MIN_TABLE_FRACTION = 0.1;

    /**
     * Checks whether a frame shows a pool table. Videos without one (like the salamander video)
     * shouldn't be filtered, because nothing in them is on felt.
     *
     * @param image the first frame of the video
     * @return true if enough of the frame is green felt
     */
    public static boolean hasTable(BufferedImage image) {
        long felt = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if (isFelt(image.getRGB(x, y))) {
                    felt++;
                }
            }
        }
        return felt >= MIN_TABLE_FRACTION * image.getWidth() * image.getHeight();
    }

    /**
     * Clears (sets to 0) every matching pixel in the binary image that isn't on the felt.
     *
     * @param image  the original frame
     * @param binary the binarized frame from the original DistanceImageBinarizer (changed in place)
     * @return the same binary array, with off-table pixels cleared
     */
    public static int[][] keepOnlyFelt(BufferedImage image, int[][] binary) {
        int height = binary.length;
        int width = binary[0].length;

        boolean[][] felt = new boolean[height][width];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                felt[y][x] = isFelt(image.getRGB(x, y));
            }
        }

        // For every pixel, how far away the nearest felt is to the left, right, above and below
        int[][] left = new int[height][width];
        int[][] right = new int[height][width];
        int[][] up = new int[height][width];
        int[][] down = new int[height][width];
        int far = Integer.MAX_VALUE / 2;

        for (int y = 0; y < height; y++) {
            int last = far;
            for (int x = 0; x < width; x++) {
                last = felt[y][x] ? 0 : last + 1;
                left[y][x] = last;
            }
            last = far;
            for (int x = width - 1; x >= 0; x--) {
                last = felt[y][x] ? 0 : last + 1;
                right[y][x] = last;
            }
        }
        for (int x = 0; x < width; x++) {
            int last = far;
            for (int y = 0; y < height; y++) {
                last = felt[y][x] ? 0 : last + 1;
                up[y][x] = last;
            }
            last = far;
            for (int y = height - 1; y >= 0; y--) {
                last = felt[y][x] ? 0 : last + 1;
                down[y][x] = last;
            }
        }

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (binary[y][x] == 1) {
                    boolean onFelt = left[y][x] <= MAX_FELT_DISTANCE
                        && right[y][x] <= MAX_FELT_DISTANCE
                        && up[y][x] <= MAX_FELT_DISTANCE
                        && down[y][x] <= MAX_FELT_DISTANCE;
                    if (!onFelt) {
                        binary[y][x] = 0;
                    }
                }
            }
        }
        return binary;
    }

    /**
     * @param rgb a pixel color from BufferedImage.getRGB
     * @return true if the pixel looks like green table felt
     */
    public static boolean isFelt(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        return g > 60 && g > r + 40 && g > b + 40;
    }
}
