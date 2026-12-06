import java.awt.image.BufferedImage;
import java.util.List;

/**
 * Finds the ball in each frame using the original processor.
 *
 * Works the same way as the original CentroidTracker: the original ImageGroupFinder
 * (BinarizingImageGroupFinder) finds the groups in the image, and the original
 * AnomalyDetector throws out centroids that jump too far.
 *
 * The only difference from CentroidTracker is which group is used: CentroidTracker takes
 * the largest group, this class takes the group closest to where the ball was last
 * (the first frame starts at the centroid the user picked).
 */
public class BallFinder {
    private final ImageGroupFinder groupFinder;
    private final int maxSize;
    private final AnomalyDetector anomalyDetector;
    private Coordinate lastBall;

    /**
     * @param groupFinder the original ImageGroupFinder used to find groups in each image
     * @param start       the ball's centroid in the first frame, picked by the user
     * @param maxSize     largest group size (pixels) that can be the ball
     * @param maxJump     how far (pixels) the ball can move between frames
     */
    public BallFinder(ImageGroupFinder groupFinder, Coordinate start, int maxSize, double maxJump) {
        this.groupFinder = groupFinder;
        this.maxSize = maxSize;
        this.lastBall = start;
        this.anomalyDetector = new AnomalyDetector(maxJump);
        // the first call sets the detector's last good position to the start
        anomalyDetector.isAnomaly(start);
    }

    /**
     * Returns the centroid of the ball in the image.
     *
     * @param image the image to search
     * @return the ball's centroid, or (-1, -1) if the ball wasn't found
     */
    public Coordinate findBall(BufferedImage image) {
        List<Group> groups = groupFinder.findConnectedGroups(image);

        Coordinate closest = null;
        double closestDistance = Double.MAX_VALUE;
        for (Group group : groups) {
            if (group.size() > maxSize) {
                continue;
            }
            Coordinate centroid = group.centroid();
            double distance = Math.hypot(centroid.x() - lastBall.x(), centroid.y() - lastBall.y());
            if (distance < closestDistance) {
                closestDistance = distance;
                closest = centroid;
            }
        }

        if (closest == null || anomalyDetector.isAnomaly(closest)) {
            return new Coordinate(-1, -1);
        }

        lastBall = closest;
        return closest;
    }
}
