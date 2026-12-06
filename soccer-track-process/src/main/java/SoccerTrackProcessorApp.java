import java.awt.image.BufferedImage;
import java.io.PrintWriter;

/**
 * The Soccer Track Processor Application.
 *
 * Built on top of the original video processor. It sets up the ball tracking exactly like
 * VideoProcessorApp (VideoProcessorArguments, VideoFrameReader, DistanceImageBinarizer,
 * EuclideanColorDistance, BinarizingImageGroupFinder, DfsBinaryGroupFinder, AnomalyDetector),
 * but uses BallFinder in place of CentroidTracker so it follows the centroid the user picked
 * instead of the largest one.
 *
 * This application takes six command-line arguments:
 * 1. The path to an input video file (for example, "match.mp4").
 * 2. The path to the output CSV file (for example, "output.csv").
 * 3. The ball's hex color in the format RRGGBB (for example, "FFFFFF" for a white ball).
 * 4. An integer threshold for binarization (for example, 100).
 * 5. The x of the ball's centroid in the first frame (picked by the user).
 * 6. The y of the ball's centroid in the first frame (picked by the user).
 *
 * For each frame, a CSV row "seconds,ballX,ballY,lineX,side" is written:
 * - ballX, ballY: the ball's centroid, or -1,-1 if the ball wasn't found
 * - lineX: the x position of the halfway line at the ball's height, or -1 if not found
 * - side: LEFT or RIGHT of the halfway line (from the camera's view), or UNKNOWN before the first time
 *   both the ball and the line are found. When either is missing, the last known side is kept.
 *
 * Usage:
 *   java SoccerTrackProcessorApp <input_video> <output_csv> <hex_ball_color> <threshold> <ball_x> <ball_y>
 */
public class SoccerTrackProcessorApp {
    private static final String USAGE =
        "Usage: java SoccerTrackProcessorApp <input_video> <output_csv> <hex_ball_color> <threshold> <ball_x> <ball_y>";

    // Groups bigger than this (pixels) are never the ball
    private static final int MAX_BALL_SIZE = 60;
    // How far (pixels) the ball can move between frames
    private static final double MAX_BALL_JUMP = 100;
    // The field lines are white, so the halfway line is always found with a white binarizer
    private static final int LINE_COLOR = 0xFFFFFF;
    private static final int LINE_THRESHOLD = 100;

    public static void main(String[] args) {
        if (args.length < 6) {
            System.out.println(USAGE);
            return;
        }

        VideoProcessorArguments arguments = null;
        Coordinate ballStart = null;
        try {
            arguments = new VideoProcessorArguments(args);
            ballStart = new Coordinate(Integer.parseInt(args[4]), Integer.parseInt(args[5]));
        } catch (NumberFormatException e) {
            System.err.println("Ball x and y must be integers.");
            return;
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            return;
        }

        String inputPath = arguments.getInputPath();
        String outputCsv = arguments.getOutputCsv();
        int targetColor = arguments.getTargetColor();
        int threshold = arguments.getThreshold();

        // Same setup as VideoProcessorApp
        ColorDistanceFinder distanceFinder = new EuclideanColorDistance();
        ImageBinarizer binarizer = new DistanceImageBinarizer(distanceFinder, targetColor, threshold);
        ImageGroupFinder groupFinder = new BinarizingImageGroupFinder(binarizer, new DfsBinaryGroupFinder());

        // BallFinder in place of CentroidTracker
        BallFinder ballFinder = new BallFinder(groupFinder, ballStart, MAX_BALL_SIZE, MAX_BALL_JUMP);

        // The field lines are white, so the halfway line uses its own white binarizer
        ImageBinarizer lineBinarizer = new DistanceImageBinarizer(distanceFinder, LINE_COLOR, LINE_THRESHOLD);
        HalfwayLineFinder lineFinder = new HalfwayLineFinder();
        String side = "UNKNOWN";

        try (VideoFrameReader reader = new VideoFrameReader(inputPath);
             PrintWriter writer = new PrintWriter(outputCsv)) {
            TimestampedFrame frame;
            while ((frame = reader.nextFrame()) != null) {
                BufferedImage image = frame.image();
                double seconds = frame.seconds();

                Coordinate ball = ballFinder.findBall(image);

                boolean[] fieldRows = FieldMask.findFieldRows(image);
                HalfwayLine line = lineFinder.findLine(lineBinarizer.toBinaryArray(image), fieldRows);

                int lineX = -1;
                if (ball.x() != -1 && line != null) {
                    lineX = line.xAt(ball.y());
                    if (ball.x() < lineX) {
                        side = "LEFT";
                    } else {
                        side = "RIGHT";
                    }
                }

                writer.println(seconds + "," + ball.x() + "," + ball.y() + "," + lineX + "," + side);
            }
        } catch (Exception e) {
            System.err.println("Error processing video: " + inputPath);
            e.printStackTrace();
        }
    }
}
