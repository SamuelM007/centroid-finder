/** Where a processing job is: still running, finished with a CSV, or failed. */
export type JobStatus = 'processing' | 'done' | 'error';

/** How far along a running job is. */
export interface JobProgress {
  /** How much of the video has been processed, 0–99. */
  percent: number;
  /** Estimated time left, in seconds. */
  secondsRemaining: number;
  /** How many videos the server is processing at once, including this one. */
  jobsRunning: number;
}

/** One row of the backend's jobs table, as returned by `GET /api/jobs` and `GET /api/jobs/{id}`. */
export interface Job {
  /** UUID the server created when the job started. */
  id: string;
  /** Name of the video in the server's `videos/` folder. */
  fileName: string;
  /** Target color as six hex digits, without `#` (e.g. `"660005"`). */
  targetColor: string;
  /** Maximum color distance (0–441) for a pixel to count as a match. */
  threshold: number;
  status: JobStatus;
  /** When the job started, in UTC, formatted `"YYYY-MM-DD HH:MM:SS"` (SQLite's format). */
  createdAt: string;
  /** Only present while the job is processing, once the server has worked it out. */
  progress?: JobProgress;
}

/** Response of `GET /api/process/{jobId}/status`. */
export interface JobStatusResponse {
  status: JobStatus;
  /** URL of the result CSV. Only present when `status` is `"done"`. */
  result?: string;
  /** Error message. Only present when `status` is `"error"`. */
  error?: string;
  /** Only present when `status` is `"processing"`, once the server has worked it out. */
  progress?: JobProgress;
}

/**
 * Everything the pages need from the backend.
 *
 * There are two implementations with the same methods: `realApi`, which calls the
 * Spring Boot server, and `mockApi`, which uses local mock data. Pages import `api`
 * from `api/index.ts` and never need to know which one they got.
 */
export interface Api {
  /** File names of the available videos. */
  getVideos(): Promise<string[]>;
  /**
   * Uploads a video to the server's `videos/` folder.
   * @param onProgress called with how much has been sent, 0–100
   * @param signal cancels the upload when aborted
   * @returns the video's file name on the server
   * @throws Error with the server's message if it was refused, or if it was canceled
   */
  uploadVideo(file: File, onProgress: (percent: number) => void, signal: AbortSignal): Promise<string>;
  /** Every job, newest first. */
  getJobs(): Promise<Job[]>;
  /** One job, or `null` if there's no job with this ID. */
  getJob(jobId: string): Promise<Job | null>;
  /**
   * Starts processing a video with the given settings.
   * @param targetColor six hex digits without `#`
   * @returns the new job's ID
   * @throws Error with the server's message if the job couldn't be started
   */
  startProcessing(fileName: string, targetColor: string, threshold: number): Promise<string>;
  /** A job's current status, plus the CSV URL once it's done. */
  getJobStatus(jobId: string): Promise<JobStatusResponse>;
  /**
   * The CSV rows a job has written so far, even while it's processing. Empty if there are no new ones.
   * @param from how many characters of the CSV to skip (the ones already received)
   */
  getLiveRows(jobId: string, from: number): Promise<string>;
  /** The text of a finished job's CSV (`seconds,x,y,side,hits,shots` per frame). */
  getResultCsv(jobId: string): Promise<string>;
  /**
   * Deletes a job and its results, stopping it first if it's still processing. The video is kept.
   * @throws Error with the server's message if it couldn't be deleted
   */
  deleteJob(jobId: string): Promise<void>;
  /** True if the server answers `GET /api/health`. Never throws. */
  checkHealth(): Promise<boolean>;
  /** URL to play a video in a `<video>` element. */
  videoUrl(fileName: string): string;
  /** URL of a video's first frame as an image. */
  thumbnailUrl(fileName: string): string;
  /** URL to download a job's CSV. */
  resultUrl(jobId: string): string;
}
