package api;

/**
 * How far along a processing job is. Sent to the frontend as JSON.
 *
 * @param percent          how much of the video has been processed, 0 to 99 (a finished job has no progress)
 * @param secondsRemaining estimated time left
 * @param jobsRunning      how many videos are being processed at once, including this one
 */
public record JobProgress(int percent, long secondsRemaining, int jobsRunning) {}
