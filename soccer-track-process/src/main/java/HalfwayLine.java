/**
 * The halfway line found in a frame.
 *
 * Because of the camera angle the line is not perfectly vertical, so it is stored
 * as two points: where it is at the top of the field and where it is at the bottom.
 */
public record HalfwayLine(int xTop, int yTop, int xBottom, int yBottom) {

    /**
     * @param y a row in the frame
     * @return the x position of the line on that row
     */
    public int xAt(int y) {
        if (yBottom == yTop) {
            return xTop;
        }
        return xTop + (xBottom - xTop) * (y - yTop) / (yBottom - yTop);
    }
}
