import java.awt.image.BufferedImage;

/**
 * Finds which rows of a frame are part of the soccer field (grass).
 *
 * A row counts as field when most of its pixels are green.
 * This is used to ignore the crowd, ad boards and score overlays above and below the pitch.
 */
public class FieldMask {
    // Only check every 4th pixel in a row, that is plenty to tell if the row is grass
    private static final int PIXEL_STEP = 4;
    // At least half the checked pixels must be green for the row to count as field
    private static final double MIN_GREEN_FRACTION = 0.5;

    /**
     * @param image the frame to check
     * @return an array the height of the image, true for rows that are mostly grass
     */
    public static boolean[] findFieldRows(BufferedImage image) {
        boolean[] fieldRows = new boolean[image.getHeight()];

        for (int y = 0; y < image.getHeight(); y++) {
            int green = 0;
            int checked = 0;
            for (int x = 0; x < image.getWidth(); x += PIXEL_STEP) {
                if (isGreen(image.getRGB(x, y))) {
                    green++;
                }
                checked++;
            }
            fieldRows[y] = green >= checked * MIN_GREEN_FRACTION;
        }

        return fieldRows;
    }

    /**
     * @param rgb a pixel color from BufferedImage.getRGB
     * @return true if the pixel looks like grass
     */
    public static boolean isGreen(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        return g > 50 && g > r + 10 && g > b + 30 && r > b;
    }
}
