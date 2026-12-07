import java.awt.image.BufferedImage;
import java.io.File;
import java.io.PrintWriter;
import javax.imageio.ImageIO;

/**
 * The Pool Track Processor Application.
 *
 * The same as the original VideoProcessorApp (same arguments, same CSV output, same classes),
 * except the groups come from FeltImageGroupFinder, which only keeps matching pixels that are
 * on the table's felt. That stops the scoreboard, TV logo and pockets from being tracked.
 *
 * This application takes four command-line arguments:
 * 1. The path to an input video file (for example, "pool.mp4").
 * 2. The path to the output CSV file (for example, "output.csv").
 * 3. A target hex color in the format RRGGBB (for example, "F0FBC6" for the cue ball).
 * 4. An integer threshold for binarization.
 *
 * For each frame, a CSV row "seconds,x,y,side,hits" is written with the centroid of the largest
 * group on the felt, or "seconds,-1,-1,UNKNOWN,hits" if no group is found. The side is TOP or
 * BOTTOM, the half of the table the centroid is in (split at the middle pockets, see TableHalves).
 * Hits is how many times the cue ball has hit another ball so far (see CollisionCounter).
 * Like VideoProcessorApp, centroids that jump more than 50 pixels are written as -1,-1, but if
 * that keeps happening for more than 15 frames in a row, the new position is accepted.
 * The first frame (after the felt filter) is also saved as "firstFrameBinarized.png".
 *
 * Usage:
 *   java PoolTrackProcessorApp <input_video> <output_csv> <hex_target_color> <threshold>
 */
public class PoolTrackProcessorApp {
    // After this many anomalies in a row, the ball is taken to really be at the new spot
    private static final int MAX_ANOMALIES_IN_A_ROW = 15;

    public static void main(String[] args) {
        if (args.length < 4) {
            System.out.println("Usage: java PoolTrackProcessorApp <input_video> <output_csv> <hex_target_color> <threshold>");
            return;
        }

        VideoProcessorArguments arguments = null;
        try {
            arguments = new VideoProcessorArguments(args);
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            return;
        }

        String inputPath = arguments.getInputPath();
        String outputCsv = arguments.getOutputCsv();
        int targetColor = arguments.getTargetColor();
        int threshold = arguments.getThreshold();

        ColorDistanceFinder distanceFinder = new EuclideanColorDistance();
        ImageBinarizer binarizer = new DistanceImageBinarizer(distanceFinder, targetColor, threshold);

        // Same as VideoProcessorApp, but only groups on the felt are found
        ImageGroupFinder groupFinder = new FeltImageGroupFinder(binarizer, new DfsBinaryGroupFinder());
        CentroidTracker tracker = new CentroidTracker(groupFinder);

        // Centroids that jump more than 50 pixels from the last good one are written as -1,-1
        AnomalyDetector anomalyDetector = new AnomalyDetector(50);
        // How many frames in a row have been anomalies
        int anomaliesInARow = 0;

        try (VideoFrameReader reader = new VideoFrameReader(inputPath);
             PrintWriter writer = new PrintWriter(outputCsv)) {
            int frameCount = 0;
            TableHalves tableHalves = null;
            CollisionCounter collisionCounter = null;
            TimestampedFrame frame;
            while ((frame = reader.nextFrame()) != null) {
                BufferedImage image = frame.image();
                double seconds = frame.seconds();

                // The camera doesn't move, so the table is measured once, from the first frame
                if (tableHalves == null || collisionCounter == null) {
                    tableHalves = new TableHalves(image);
                    collisionCounter = new CollisionCounter(image, distanceFinder, targetColor, threshold);
                }

                if (frameCount == 0) {
                    int[][] binaryArray = FeltFilter.keepOnlyFelt(image, binarizer.toBinaryArray(image));
                    BufferedImage binaryImage = binarizer.toBufferedImage(binaryArray);

                    ImageIO.write(binaryImage, "png", new File("firstFrameBinarized.png"));
                }

                Coordinate centroid = tracker.findLargestCentroid(image);
                if (anomalyDetector.isAnomaly(centroid)) {
                    anomaliesInARow++;
                    // The original AnomalyDetector never lets go of its last good position, so if the
                    // ball really did move far (a fast shot or a cut in the video) every frame after is
                    // an anomaly. After MAX_ANOMALIES_IN_A_ROW frames, start a new detector from here
                    if (anomaliesInARow > MAX_ANOMALIES_IN_A_ROW) {
                        anomalyDetector = new AnomalyDetector(50);
                        anomalyDetector.isAnomaly(centroid);
                        anomaliesInARow = 0;
                    } else {
                        centroid = new Coordinate(-1, -1);
                    }
                } else {
                    anomaliesInARow = 0;
                }

                int hits = collisionCounter.update(image, centroid);

                writer.println(seconds + "," + centroid.x() + "," + centroid.y() + "," + tableHalves.sideOf(centroid) + "," + hits);

                frameCount++;
            }
        } catch (Exception e) {
            System.err.println("Error processing video: " + inputPath);
            e.printStackTrace();
        }
    }
}
