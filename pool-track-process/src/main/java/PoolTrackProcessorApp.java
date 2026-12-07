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
 * If the first frame doesn't show a pool table (see FeltFilter.hasTable), the original
 * BinarizingImageGroupFinder is used instead, so other videos can be tracked too. Their rows
 * are only "seconds,x,y", because there are no table halves, balls to hit or shots, and a centroid that
 * jumps is never accepted, so the output is the same as VideoProcessorApp's.
 *
 * This application takes four command-line arguments:
 * 1. The path to an input video file (for example, "pool.mp4").
 * 2. The path to the output CSV file (for example, "output.csv").
 * 3. A target hex color in the format RRGGBB (for example, "F0FBC6" for the cue ball).
 * 4. An integer threshold for binarization.
 *
 * For each frame, a CSV row "seconds,x,y,side,hits,shots" is written with the centroid of the largest
 * group on the felt, or "seconds,-1,-1,UNKNOWN,hits,shots" if no group is found. The side is TOP or
 * BOTTOM, the half of the table the centroid is in (split at the middle pockets, see TableHalves).
 * Hits is how many times the cue ball has hit another ball so far (see CollisionCounter).
 * Shots is how many shots have been played so far (see ShotCounter).
 * Like VideoProcessorApp, centroids that jump more than 50 pixels are written as -1,-1, but if
 * that keeps happening for more than 15 frames in a row on a pool table, the new position is accepted.
 * The first frame (after the felt filter) is also saved as "firstFrameBinarized.png".
 *
 * Usage:
 *   java PoolTrackProcessorApp <input_video> <output_csv> <hex_target_color> <threshold>
 */
public class PoolTrackProcessorApp {
    // After this many anomalies in a row, the ball is taken to really be at the new spot
    private static final int MAX_ANOMALIES_IN_A_ROW = 15;
    // How often the CSV rows are saved to the file
    private static final int FRAMES_PER_SAVE = 10;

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

        // Centroids that jump more than 50 pixels from the last good one are written as -1,-1
        AnomalyDetector anomalyDetector = new AnomalyDetector(50);
        // How many frames in a row have been anomalies
        int anomaliesInARow = 0;

        try (VideoFrameReader reader = new VideoFrameReader(inputPath);
             PrintWriter writer = new PrintWriter(outputCsv)) {
            int frameCount = 0;
            CentroidTracker tracker = null;
            // These stay null if the video has no pool table
            TableHalves tableHalves = null;
            CollisionCounter collisionCounter = null;
            ShotCounter shotCounter = null;
            TimestampedFrame frame;
            while ((frame = reader.nextFrame()) != null) {
                BufferedImage image = frame.image();
                double seconds = frame.seconds();

                // The camera doesn't move, so the table is found and measured once, from the first frame
                if (tracker == null) {
                    int[][] binaryArray = binarizer.toBinaryArray(image);
                    ImageGroupFinder groupFinder;
                    if (FeltFilter.hasTable(image)) {
                        // Same as VideoProcessorApp, but only groups on the felt are found
                        groupFinder = new FeltImageGroupFinder(binarizer, new DfsBinaryGroupFinder());
                        tableHalves = new TableHalves(image);
                        collisionCounter = new CollisionCounter(image, distanceFinder, targetColor, threshold);
                        shotCounter = new ShotCounter(image, distanceFinder, targetColor, threshold);
                        FeltFilter.keepOnlyFelt(image, binaryArray);
                    } else {
                        groupFinder = new BinarizingImageGroupFinder(binarizer, new DfsBinaryGroupFinder());
                    }
                    tracker = new CentroidTracker(groupFinder);

                    BufferedImage binaryImage = binarizer.toBufferedImage(binaryArray);

                    ImageIO.write(binaryImage, "png", new File("firstFrameBinarized.png"));
                }

                Coordinate centroid = tracker.findLargestCentroid(image);
                if (anomalyDetector.isAnomaly(centroid)) {
                    anomaliesInARow++;
                    // The original AnomalyDetector never lets go of its last good position, so if the
                    // ball really did move far (a fast shot or a cut in the video) every frame after is
                    // an anomaly. After MAX_ANOMALIES_IN_A_ROW frames, start a new detector from here
                    // (only for pool: without the felt filter, the new position is often something
                    // in the background, so waiting for the object to come back works better)
                    if (tableHalves != null && anomaliesInARow > MAX_ANOMALIES_IN_A_ROW) {
                        anomalyDetector = new AnomalyDetector(50);
                        anomalyDetector.isAnomaly(centroid);
                        anomaliesInARow = 0;
                    } else {
                        centroid = new Coordinate(-1, -1);
                    }
                } else {
                    anomaliesInARow = 0;
                }

                String row = seconds + "," + centroid.x() + "," + centroid.y();
                if (tableHalves != null && collisionCounter != null && shotCounter != null) {
                    row += "," + tableHalves.sideOf(centroid) + "," + collisionCounter.update(image, centroid)
                         + "," + shotCounter.update(image, centroid);
                }
                writer.println(row);

                frameCount++;
                // Save the rows so far, so the server can show how far along the job is
                if (frameCount % FRAMES_PER_SAVE == 0) {
                    writer.flush();
                }
            }
        } catch (Exception e) {
            System.err.println("Error processing video: " + inputPath);
            e.printStackTrace();
        }
    }
}
