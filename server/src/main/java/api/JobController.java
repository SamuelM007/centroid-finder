package api;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import org.springframework.core.io.FileSystemResource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST routes for video processing jobs: starting a job, checking its status,
 * listing and deleting jobs, and downloading a finished job's CSV.
 * Jobs are stored in the database through {@link JobRepository}.
 */
@RestController
public class JobController {

private final JobRepository jobs;
private final JobProgressTracker progress;
// the processors that are running now, by job id, so a job can be stopped when it's deleted
private final Map<String, Process> processes = new ConcurrentHashMap<>();

/**
 * Creates the controller. Spring passes in both arguments automatically.
 *
 * @param jobs     the repository used to save and look up jobs
 * @param progress works out how far along the running jobs are
 */
public JobController(JobRepository jobs, JobProgressTracker progress) {
    this.jobs = jobs;
    this.progress = progress;
}

/**
 * Starts processing a video in the background. Handles
 * {@code POST /api/process/{fileName}?targetColor=RRGGBB&threshold=N}.
 *
 * Checks every input first, then creates a job in the database and runs the processor jar
 * as a separate process. When that process exits, the job is marked {@code done}
 * (exit code 0) or {@code error}.
 *
 * @param fileName    the name of a video file in the {@code videos/} folder
 * @param targetColor the color to track, as 6 hex digits like {@code FF0000} (any case)
 * @param threshold   the color distance threshold for binarizing, 0 to 441
 * @return 202 with {@code {"jobId": "..."}}, 400 if a param is missing or invalid,
 *         404 if the video doesn't exist, or 500 if the processor couldn't be started
 */
 @PostMapping("/api/process/{fileName}")
public ResponseEntity<Map<String, String>> startProcess(@PathVariable String fileName,
                                           @RequestParam String targetColor,
                                           @RequestParam Integer threshold) {
    // validate everything before touching the file system or starting a process.
    // a bad value throws InvalidInputException, which ApiExceptionHandler turns into a 400
    String color = InputValidator.requireHexColor(targetColor);
    int checkedThreshold = InputValidator.requireThreshold(threshold);
    File video = InputValidator.requireVideoFile(fileName);
    // make sure the video actually exists before starting a job for it
    if (!video.isFile()) {
        return ResponseEntity.status(404).body(Map.of("error", "Video not found: " + fileName));
    }
   // random unique id for this job, also used as the name of its output csv
   String jobId = UUID.randomUUID().toString();
    File csv = new File("metadata/" + jobId + ".csv");
    // runs the pool processor jar as its own process (the original processor plus the felt filter):
    // java -jar pooltracker.jar <input video> <output csv> <target color> <threshold>
    ProcessBuilder builder = new ProcessBuilder("java", "-jar", "../pool-track-process/target/pooltracker.jar",
        video.getPath(),
        csv.getPath(),
        color,
        String.valueOf(checkedThreshold));
    // throw away the processor's console output so it doesn't fill up the server log
    builder.redirectOutput(ProcessBuilder.Redirect.DISCARD);
    builder.redirectError(ProcessBuilder.Redirect.DISCARD);
    // create the job row before starting, so a fast exit can't update a row that doesn't exist yet
    jobs.create(jobId, fileName, color, checkedThreshold);
    try {
        // start the processor in the background. this doesn't wait for it to finish
        Process process = builder.start();
        processes.put(jobId, process);
        progress.start(jobId, video, csv, color, checkedThreshold);
        // when the processor exits, mark the job done if it succeeded (exit code 0), otherwise error
        process.onExit().thenAccept(p -> {
            processes.remove(jobId);
            progress.finish(jobId);
            jobs.updateStatus(jobId, p.exitValue() == 0 ? JobStatus.DONE : JobStatus.ERROR);
        });
    } catch (IOException e) {
        // the processor couldn't be started at all (for example java isn't on the PATH)
        jobs.updateStatus(jobId, JobStatus.ERROR);
        return ResponseEntity.internalServerError().body(Map.of("error", "Error starting job"));
    }
    // 202 Accepted: the job was started but isn't finished yet. the frontend uses the id to poll its status
    //Express version: res.status(202).send(jobId)
    return ResponseEntity.accepted().body(Map.of("jobId", jobId));

}

/**
 * Returns the current status of a job. Handles {@code GET /api/process/{jobId}/status}.
 *
 * @param jobId the ID returned when the job was started
 * @return 200 with {@code {"status": ...}}. A {@code done} job also includes a {@code result} link
 *         to its CSV, and an {@code error} job includes an {@code error} message. A {@code processing}
 *         job includes its {@link JobProgress} as {@code progress}, once it's known.
 *         Returns 400 if the ID isn't a valid UUID, or 404 if no job has this ID.
 */
@GetMapping("/api/process/{jobId}/status")
public ResponseEntity<Map<String, Object>> jobStatus(@PathVariable String jobId){
    InputValidator.requireJobId(jobId);
    JobStatus status = jobs.findStatus(jobId);
    if (status == null) {
        return ResponseEntity.status(404).body(Map.of("error", "Job ID not found"));
    }
    if (status == JobStatus.DONE) {
        return ResponseEntity.ok(Map.of("status", status.value(), "result", "/api/result/" + jobId));
    }
    if (status == JobStatus.ERROR) {
        return ResponseEntity.ok(Map.of("status", status.value(), "error", "Error processing video"));
    }
    JobProgress current = progress.find(jobId);
    if (current != null) {
        return ResponseEntity.ok(Map.of("status", status.value(), "progress", current));
    }
    return ResponseEntity.ok(Map.of("status", status.value()));
}

/**
 * Returns the CSV rows a job has written so far, even while it's still processing. The live view
 * asks for this again and again. Handles {@code GET /api/process/{jobId}/rows?from=N}.
 *
 * @param jobId the job's ID
 * @param from  how many characters of the CSV to skip, so only new rows are sent
 * @return 200 with the new rows as {@code text/csv} (empty if there are none), 400 if the ID or
 *         {@code from} is invalid, or 404 if no job has this ID
 */
@GetMapping("/api/process/{jobId}/rows")
public ResponseEntity<?> liveRows(@PathVariable String jobId, @RequestParam(defaultValue = "0") long from) {
    InputValidator.requireJobId(jobId);
    if (from < 0) {
        throw new InvalidInputException("from must be 0 or more");
    }
    if (jobs.findStatus(jobId) == null) {
        return ResponseEntity.status(404).body(Map.of("error", "Job ID not found"));
    }
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType("text/csv"))
        .body(LiveCsv.rowsFrom(new File("metadata/" + jobId + ".csv"), from));
}

/**
 * Lists every job, newest first. Handles {@code GET /api/jobs}.
 *
 * @return 200 with a JSON array of jobs, each with {@code id, fileName, targetColor,
 *         threshold, status, createdAt}, plus {@code progress} while it's processing
 */
@GetMapping("/api/jobs")
public ResponseEntity<List<Map<String, Object>>> getAllJobs() {
    List<Map<String, Object>> all = jobs.findAll();
    all.forEach(this::addProgress);
    return ResponseEntity.ok(all);
}

/**
 * Returns one job with its settings and status. Handles {@code GET /api/jobs/{jobId}}.
 *
 * @param jobId the job's ID
 * @return 200 with the job, 400 if the ID isn't a valid UUID, or 404 if no job has this ID
 */
@GetMapping("/api/jobs/{jobId}")
public ResponseEntity<?> getJob(@PathVariable String jobId) {
    InputValidator.requireJobId(jobId);
    Map<String, Object> job = jobs.findById(jobId);
    if (job == null) {
        return ResponseEntity.status(404).body(Map.of("error", "Job ID not found"));
    }
    addProgress(job);
    return ResponseEntity.ok(job);
}

/**
 * Deletes a job and its CSV, stopping it first if it's still processing. The video is kept.
 * Handles {@code DELETE /api/jobs/{jobId}}.
 *
 * @param jobId the job's ID
 * @return 204 when it's deleted, 400 if the ID isn't a valid UUID, 404 if no job has this ID,
 *         or 500 if the CSV couldn't be deleted (the job is kept, so it can be tried again)
 * @throws InterruptedException if the server shuts down while waiting for the processor to stop
 */
@DeleteMapping("/api/jobs/{jobId}")
public ResponseEntity<?> deleteJob(@PathVariable String jobId) throws InterruptedException {
    InputValidator.requireJobId(jobId);
    if (jobs.findStatus(jobId) == null) {
        return ResponseEntity.status(404).body(Map.of("error", "Job ID not found"));
    }
    Process process = processes.get(jobId);
    if (process != null) {
        process.destroyForcibly();
        // Windows can't delete the csv until the processor has let go of it
        process.waitFor(5, TimeUnit.SECONDS);
    }
    try {
        Files.deleteIfExists(new File("metadata/" + jobId + ".csv").toPath());
    } catch (IOException e) {
        return ResponseEntity.internalServerError()
            .body(Map.of("error", "Couldn't delete the job's results. They may be in use, so try again."));
    }
    jobs.delete(jobId);
    return ResponseEntity.noContent().build();
}

/** Adds {@code progress} to a job from the database, if it's running and its progress is known. */
private void addProgress(Map<String, Object> job) {
    JobProgress current = progress.find((String) job.get("id"));
    if (current != null) {
        job.put("progress", current);
    }
}

/**
 * Returns the CSV output of a finished job. Handles {@code GET /api/result/{jobId}}.
 * Each row is {@code seconds,x,y,side,hits} for one frame.
 *
 * @param jobId the job's ID
 * @return 200 with the CSV as {@code text/csv}, 400 if the ID isn't a valid UUID,
 *         404 if no job has this ID, the job failed, or its CSV file is missing,
 *         or 409 if the job is still processing
 */
@GetMapping("/api/result/{jobId}")
public ResponseEntity<?> getResult(@PathVariable String jobId) {
    // only well-formed, real job ids are ever turned into a file path
    InputValidator.requireJobId(jobId);
    JobStatus status = jobs.findStatus(jobId);
    if (status == null) {
        return ResponseEntity.status(404).body(Map.of("error", "Job ID not found"));
    }
    if (status == JobStatus.PROCESSING) {
        return ResponseEntity.status(409).body(Map.of("error", "Result not ready yet; the job is still processing"));
    }
    // each job writes its output to metadata/<jobId>.csv
    File csv = new File("metadata/" + jobId + ".csv");
    // only send the csv once the job finished successfully and the file is actually there
    if (status != JobStatus.DONE || !csv.isFile()) {
        return ResponseEntity.status(404).body(Map.of("error", "Result not available for this job"));
    }
    // send the csv file as text/csv so the browser can show or download it
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType("text/csv"))
        .body(new FileSystemResource(csv));
}
}
