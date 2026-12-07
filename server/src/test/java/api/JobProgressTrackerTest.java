package api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import api.JobProgressTracker.Sample;
import api.ProcessingEstimate.Workload;

/** Tests the time estimate, reading progress from the CSV, and the time left. */
public class JobProgressTrackerTest {

    private static final Workload WORK = new Workload(1_000_000, 20, 600, 1280 * 720, 200);

    @TempDir
    Path folder;

    private double lastSecondsOf(String csv) throws Exception {
        Path file = folder.resolve("job.csv");
        Files.writeString(file, csv);
        return LiveCsv.lastSeconds(file.toFile());
    }

    private static Deque<Sample> samples(Sample... samples) {
        return new ArrayDeque<>(List.of(samples));
    }

    // ProcessingEstimate

    @Test
    void estimateGrowsWithEveryFactor() {
        double base = ProcessingEstimate.totalSeconds(WORK, 1);
        assertTrue(ProcessingEstimate.totalSeconds(new Workload(9_000_000, 20, 600, 1280 * 720, 200), 1) > base, "bigger file");
        assertTrue(ProcessingEstimate.totalSeconds(new Workload(1_000_000, 40, 1200, 1280 * 720, 200), 1) > base, "longer video");
        assertTrue(ProcessingEstimate.totalSeconds(new Workload(1_000_000, 20, 600, 1920 * 1080, 200), 1) > base, "more pixels");
        assertTrue(ProcessingEstimate.totalSeconds(new Workload(1_000_000, 20, 600, 1280 * 720, 90_000), 1) > base, "more matches");
        assertTrue(ProcessingEstimate.totalSeconds(WORK, 2) > base, "more jobs");
    }

    @Test
    void higherThresholdMatchesMorePixelsOnTheTable() {
        // one row: white (off the table), felt, light gray ball, white ball, felt, white (off the table)
        BufferedImage frame = new BufferedImage(6, 1, BufferedImage.TYPE_INT_RGB);
        int[] row = {0xFFFFFF, 0x009010, 0xC8C8C8, 0xFFFFFF, 0x009010, 0xFFFFFF};
        frame.setRGB(0, 0, 6, 1, row, 0, 6);
        assertEquals(1, JobProgressTracker.countMatchingPixels(frame, 0xFFFFFF, 20));
        assertEquals(2, JobProgressTracker.countMatchingPixels(frame, 0xFFFFFF, 120));
        assertEquals(4, JobProgressTracker.countMatchingPixels(frame, 0xFFFFFF, 441));
    }

    @Test
    void everyMatchCountsWithoutATable() {
        BufferedImage frame = new BufferedImage(4, 1, BufferedImage.TYPE_INT_RGB);
        frame.setRGB(0, 0, 4, 1, new int[] {0x660005, 0xEE5068, 0x660005, 0xEE5068}, 0, 4);
        assertEquals(2, JobProgressTracker.countMatchingPixels(frame, 0x660005, 67));
    }

    // LiveCsv

    @Test
    void readsTheLastRow() throws Exception {
        assertEquals(0.5, lastSecondsOf("0.0,1,2,TOP,0\n0.5,3,4,TOP,0\n"));
        assertEquals(0.5, lastSecondsOf("0.0,1,2,TOP,0\r\n0.5,3,4,TOP,0\r\n"));
        assertEquals(2.5, lastSecondsOf("2.5,1,2,TOP,0\n"));
    }

    @Test
    void ignoresAPartlyWrittenRow() throws Exception {
        assertEquals(1.5, lastSecondsOf("1.0,1,2,TOP,0\n1.5,1,2,TOP,0\n173.6"));
        assertEquals(0, lastSecondsOf("0.03"));
    }

    @Test
    void readsTheEndOfALongFile() throws Exception {
        StringBuilder csv = new StringBuilder();
        for (int i = 0; i <= 5000; i++) {
            csv.append(i / 10.0).append(",1280,720,BOTTOM,12\n");
        }
        assertEquals(500, lastSecondsOf(csv.toString()));
    }

    @Test
    void missingOrEmptyCsvIsZero() throws Exception {
        assertEquals(0, LiveCsv.lastSeconds(new File(folder.toFile(), "missing.csv")));
        assertEquals(0, lastSecondsOf(""));
    }

    @Test
    void readsOnlyNewCompleteRows() throws Exception {
        File csv = folder.resolve("live.csv").toFile();
        assertEquals("", LiveCsv.rowsFrom(csv, 0));
        Files.writeString(csv.toPath(), "0.0,1,2,TOP,0\n0.5,3,");
        String first = LiveCsv.rowsFrom(csv, 0);
        assertEquals("0.0,1,2,TOP,0\n", first);
        assertEquals("", LiveCsv.rowsFrom(csv, first.length()));
        Files.writeString(csv.toPath(), "0.0,1,2,TOP,0\n0.5,3,4,TOP,0\n1.0");
        assertEquals("0.5,3,4,TOP,0\n", LiveCsv.rowsFrom(csv, first.length()));
        assertEquals("", LiveCsv.rowsFrom(csv, 9999));
    }

    // secondsRemaining

    @Test
    void usesTheEstimateBeforeAnythingIsMeasured() {
        assertEquals(97, JobProgressTracker.secondsRemaining(samples(new Sample(0, 0)), 3, 100));
    }

    @Test
    void usesOnlyTheMeasuredSpeedAfterAWhile() {
        // a quarter done in 20 seconds: 60 seconds left, whatever the estimate said
        Deque<Sample> samples = samples(new Sample(0, 0), new Sample(20, 0.25));
        assertEquals(60, JobProgressTracker.secondsRemaining(samples, 20, 1000), 0.001);
        assertEquals(55, JobProgressTracker.secondsRemaining(samples, 25, 1000), 0.001);
    }

    @Test
    void mixesBothAtTheStart() {
        // after 5 of 10 seconds: halfway between the measured total (50) and the estimate (100)
        assertEquals(0.9 * 75, JobProgressTracker.secondsRemaining(samples(new Sample(0, 0), new Sample(5, 0.1)), 5, 100), 0.001);
    }

    @Test
    void neverGoesBelowOneSecond() {
        assertEquals(1, JobProgressTracker.secondsRemaining(samples(new Sample(0, 0)), 500, 100));
    }

    @Test
    void forgetsOldSpeeds() {
        Deque<Sample> samples = samples(new Sample(0, 0));
        // slow for a minute, then four times as fast
        for (int t = 2; t <= 60; t += 2) {
            JobProgressTracker.addSample(samples, new Sample(t, t * 0.001));
        }
        for (int t = 62; t <= 120; t += 2) {
            JobProgressTracker.addSample(samples, new Sample(t, 0.06 + (t - 60) * 0.004));
        }
        // 0.3 done at 0.004 per second
        assertEquals(175, JobProgressTracker.secondsRemaining(samples, 120, 9999), 1);
    }

    @Test
    void progressNeverGoesBackwards() {
        Deque<Sample> samples = samples(new Sample(0, 0), new Sample(5, 0.5));
        JobProgressTracker.addSample(samples, new Sample(6, 0.4));
        assertEquals(0.5, samples.getLast().done());
    }

    // find

    @Test
    void jobsThatArentRunningHaveNoProgress() {
        JobProgressTracker tracker = new JobProgressTracker();
        assertNull(tracker.find("unknown"));
    }
}
