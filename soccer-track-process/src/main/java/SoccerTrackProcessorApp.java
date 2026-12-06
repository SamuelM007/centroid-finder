import java.awt.image.BufferedImage;
import java.io.PrintWriter;
import java.util.List;

/**
 * The Soccer Track Processor Application.
 *
 * Built on top of the original video processor. It reuses VideoProcessorArguments,
 * VideoFrameReader, DistanceImageBinarizer, EuclideanColorDistance and DfsBinaryGroupFinder
 * without changing them.
 *
 * This application takes four command-line arguments (same as VideoProcessorApp):
 * 1. The path to an input video file (for example, "match.mp4").
 * 2. The path to the output CSV file (for example, "output.csv").
 * 3. The ball's hex color in the format RRGGBB (for example, "FFFFFF" for a white ball).
 * 4. An integer threshold for binarization (for example, 100).
 *
 * For each frame, a CSV row "seconds,ballX,ballY,lineX,side" is written:
 * - ballX, ballY: the ball's centroid, or -1,-1 if the ball wasn't found
 * - lineX: the x position of the halfway line at the ball's height, or -1 if not found
 * - side: LEFT or RIGHT of the halfway line (from the camera's view), or UNKNOWN before the first time
 *   both the ball and the line are found. When either is missing, the last known side is kept.
 *
 * Usage:
 *   java SoccerTrackProcessorApp <input_video> <output_csv> <hex_ball_color> <threshold>
 */
public class SoccerTrackProcessorApp {
    // Group sizes (pixels) that can be the ball, for a 1920x1080 broadcast camera view
    private static final int MIN_BALL_SIZE = 4;
    private static final int MAX_BALL_SIZE = 60;

    public static void main(String[] args) {
        if (args.length < 4) {
            System.out.println("Usage: java SoccerTrackProcessorApp <input_video> <output_csv> <hex_ball_color> <threshold>");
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

        // Original processor classes
        ColorDistanceFinder distanceFinder = new EuclideanColorDistance();
        ImageBinarizer binarizer = new DistanceImageBinarizer(distanceFinder, targetColor, threshold);
        BinaryGroupFinder groupFinder = new DfsBinaryGroupFinder();

        // Soccer classes
        BallFinder ballFinder = new BallFinder(MIN_BALL_SIZE, MAX_BALL_SIZE);
        HalfwayLineFinder lineFinder = new HalfwayLineFinder();
        String side = "UNKNOWN";

        try (VideoFrameReader reader = new VideoFrameReader(inputPath);
             PrintWriter writer = new PrintWriter(outputCsv)) {
            TimestampedFrame frame;
            while ((frame = reader.nextFrame()) != null) {
                BufferedImage image = frame.image();
                double seconds = frame.seconds();

                int[][] binary = binarizer.toBinaryArray(image);
                boolean[] fieldRows = FieldMask.findFieldRows(image);
                List<Group> groups = groupFinder.findConnectedGroups(binary);

                Coordinate ball = ballFinder.findBall(image, binary, groups, fieldRows);
                HalfwayLine line = lineFinder.findLine(binary, fieldRows);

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
