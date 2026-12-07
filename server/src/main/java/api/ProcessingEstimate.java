package api;

/**
 * Estimates how long a job will take before any of it has been measured. Uses the video's file
 * size, length and frame size, how many pixels match the color and threshold, and how many
 * videos are being processed at once.
 *
 * The speeds were measured on one laptop, so other computers will be faster or slower.
 * {@link JobProgressTracker} switches to the job's real speed after a few seconds.
 */
final class ProcessingEstimate {
    // Starting Java and opening the video
    static final double STARTUP_SECONDS = 1.5;
    // Time to check one pixel of one frame (color distance, felt filter, hit counter)
    static final double SECONDS_PER_PIXEL = 55e-9;
    // Extra time for each matching pixel, which the group finder has to visit. A higher threshold matches more
    static final double SECONDS_PER_MATCHING_PIXEL = 1800e-9;
    // Time to decode one byte of the video file
    static final double SECONDS_PER_FILE_BYTE = 50e-9;
    // How much each extra video being processed at the same time slows down every job
    static final double SLOWDOWN_PER_EXTRA_JOB = 0.2;

    private ProcessingEstimate() {}

    /**
     * What the estimate needs to know about a job.
     *
     * @param fileBytes      size of the video file
     * @param seconds        length of the video
     * @param frames         number of frames in the video
     * @param pixelsPerFrame width times height
     * @param matchingPixels pixels on the table in the first frame that match the color and threshold
     */
    record Workload(long fileBytes, double seconds, long frames, long pixelsPerFrame, long matchingPixels) {}

    /**
     * @param work        the job's video and settings
     * @param jobsRunning how many videos are being processed at once, including this one
     * @return the estimated time for the whole job, in seconds
     */
    static double totalSeconds(Workload work, int jobsRunning) {
        double perFrame = work.pixelsPerFrame() * SECONDS_PER_PIXEL
            + work.matchingPixels() * SECONDS_PER_MATCHING_PIXEL;
        double alone = STARTUP_SECONDS + work.frames() * perFrame + work.fileBytes() * SECONDS_PER_FILE_BYTE;
        return alone * (1 + SLOWDOWN_PER_EXTRA_JOB * (Math.max(1, jobsRunning) - 1));
    }
}
