package api;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

import org.bytedeco.javacv.FFmpegFrameGrabber;
import org.bytedeco.javacv.Java2DFrameConverter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Works out the progress and time left of the jobs that are running now.
 *
 * The processor writes a CSV row for every frame as it goes, so the time in the last row compared
 * to the video's length is the real progress. The time left starts as a {@link ProcessingEstimate}
 * and moves over to the job's measured speed during its first {@link #TRUST_MEASURED_AFTER} seconds.
 *
 * Only kept in memory: jobs don't survive a server restart, so their progress doesn't need to either.
 */
@Component
public class JobProgressTracker {
    private static final Logger log = LoggerFactory.getLogger(JobProgressTracker.class);

    // After measuring for this many seconds, only the measured speed is used
    static final double TRUST_MEASURED_AFTER = 10;
    // The speed is measured over about this many seconds, so it adjusts when other jobs start or finish
    static final double SPEED_WINDOW = 30;

    /** How much of the job (0 to 1) was done at a moment, in seconds since the job started. */
    record Sample(double time, double done) {}

    private static class RunningJob {
        final File csv;
        final long startNanos = System.nanoTime();
        final Deque<Sample> samples = new ArrayDeque<>();
        // null until the video has been read, and stays null if it can't be
        volatile ProcessingEstimate.Workload work;

        RunningJob(File csv) {
            this.csv = csv;
            samples.add(new Sample(0, 0));
        }
    }

    private final Map<String, RunningJob> running = new ConcurrentHashMap<>();

    /**
     * Starts following a job. The video is read in the background, so this returns right away.
     *
     * @param jobId       the job's ID
     * @param video       the video being processed
     * @param csv         the file the processor writes to
     * @param targetColor the target color, as 6 hex digits
     * @param threshold   the color distance threshold
     */
    public void start(String jobId, File video, File csv, String targetColor, int threshold) {
        RunningJob job = new RunningJob(csv);
        running.put(jobId, job);
        CompletableFuture.runAsync(() -> {
            try {
                job.work = readWorkload(video, Integer.parseInt(targetColor, 16), threshold);
            } catch (Exception e) {
                // the job still runs, the frontend just shows a bar without a percentage
                log.warn("No progress for job {}: {}", jobId, e.getMessage());
            }
        });
    }

    /** Stops following a job. Call it when the job finishes or fails. */
    public void finish(String jobId) {
        running.remove(jobId);
    }

    /**
     * @param jobId a job's ID
     * @return the job's progress, or null if it isn't running or its video couldn't be read (yet)
     */
    public JobProgress find(String jobId) {
        RunningJob job = running.get(jobId);
        if (job == null || job.work == null) {
            return null;
        }
        int jobsRunning = running.size();
        double now = (System.nanoTime() - job.startNanos) / 1e9;
        double done = Math.min(0.99, LiveCsv.lastSeconds(job.csv) / job.work.seconds());
        double estimate = ProcessingEstimate.totalSeconds(job.work, jobsRunning);
        // several browser tabs can ask about the same job at once
        synchronized (job.samples) {
            addSample(job.samples, new Sample(now, done));
            double remaining = secondsRemaining(job.samples, now, estimate);
            return new JobProgress((int) (job.samples.getLast().done() * 100), (long) Math.ceil(remaining), jobsRunning);
        }
    }

    /** Adds a sample if the job has moved on, and drops the ones too old to measure the current speed. */
    static void addSample(Deque<Sample> samples, Sample sample) {
        if (sample.done() > samples.getLast().done()) {
            samples.add(sample);
        }
        while (samples.size() > 2 && samples.getFirst().time() < sample.time() - SPEED_WINDOW) {
            samples.removeFirst();
        }
    }

    /**
     * @param samples  the job's recent progress, oldest first
     * @param now      seconds since the job started
     * @param estimate the {@link ProcessingEstimate} for the whole job, in seconds
     * @return the estimated seconds left, at least 1
     */
    static double secondsRemaining(Deque<Sample> samples, double now, double estimate) {
        Sample first = samples.getFirst();
        Sample last = samples.getLast();
        double measuredFor = last.time() - first.time();
        double total = estimate;
        if (last.done() > first.done()) {
            double measured = measuredFor / (last.done() - first.done());
            double trust = Math.min(1, measuredFor / TRUST_MEASURED_AFTER);
            total = trust * measured + (1 - trust) * estimate;
        }
        // keep counting down between updates
        double sinceLastUpdate = now - last.time();
        return Math.max(1, (1 - last.done()) * total - sinceLastUpdate);
    }

    /** Reads a video's size and length, and counts the matching pixels in its first frame. */
    static ProcessingEstimate.Workload readWorkload(File video, int targetColor, int threshold) throws IOException {
        try (FFmpegFrameGrabber grabber = new FFmpegFrameGrabber(video);
             Java2DFrameConverter converter = new Java2DFrameConverter()) {
            grabber.start();
            double seconds = grabber.getLengthInTime() / 1_000_000.0;
            BufferedImage frame = converter.convert(grabber.grabImage());
            if (frame == null || seconds <= 0) {
                throw new IOException("the video has no frames or no length");
            }
            long frames = Math.max(1, Math.round(seconds * grabber.getVideoFrameRate()));
            return new ProcessingEstimate.Workload(video.length(), seconds, frames,
                (long) frame.getWidth() * frame.getHeight(), countMatchingPixels(frame, targetColor, threshold));
        }
    }

    /**
     * Counts the pixels that match the color and threshold and will be tracked. This is a quick
     * version of the processor's FeltFilter: if at least a tenth of the frame is green felt, only
     * the pixels between the first and last felt pixel on each row count. Otherwise there's no
     * table, and every matching pixel counts.
     */
    static long countMatchingPixels(BufferedImage frame, int targetColor, int threshold) {
        long count = 0;
        long matches = 0;
        long feltPixels = 0;
        for (int y = 0; y < frame.getHeight(); y++) {
            boolean onTable = false;
            long sinceFelt = 0;
            for (int x = 0; x < frame.getWidth(); x++) {
                int rgb = frame.getRGB(x, y);
                int r = (rgb >> 16) & 0xFF;
                int g = (rgb >> 8) & 0xFF;
                int b = rgb & 0xFF;
                boolean felt = g > 60 && g > r + 40 && g > b + 40;
                if (felt) {
                    feltPixels++;
                    // everything since the last felt pixel was on the table too
                    count += sinceFelt;
                    sinceFelt = 0;
                    onTable = true;
                }
                int dr = r - ((targetColor >> 16) & 0xFF);
                int dg = g - ((targetColor >> 8) & 0xFF);
                int db = b - (targetColor & 0xFF);
                if (dr * dr + dg * dg + db * db < threshold * threshold) {
                    matches++;
                    if (felt) {
                        count++;
                    } else if (onTable) {
                        sinceFelt++;
                    }
                }
            }
        }
        boolean hasTable = feltPixels >= 0.1 * frame.getWidth() * frame.getHeight();
        return hasTable ? count : matches;
    }
}
