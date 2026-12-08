import type { Api, Job, JobProgress } from '../api/types';
import { mockJobs } from './jobs';
import { mockVideoList, MOCK_RESULT_URL, MOCK_THUMBNAIL_URL, MOCK_VIDEO_URL } from './videos';

/**
 * @file A pretend backend for `npm run dev:mock` and tests. Keeps jobs in memory, so
 * they're lost on page reload. New jobs stay "processing" for a few seconds and then
 * finish, so the status tracking can be tried without the server.
 */

/** How long a new mock job stays "processing", in milliseconds. */
export const MOCK_PROCESSING_MS = 4000;

/** Pretend network delay for every mock request, in milliseconds. */
const LATENCY_MS = 250;

/** Resolves to `value` after `ms` milliseconds, to feel like a real request. */
const delay = <T>(value: T, ms = LATENCY_MS) => new Promise<T>((resolve) => setTimeout(() => resolve(value), ms));

/** The current time in SQLite's `CURRENT_TIMESTAMP` format: `"YYYY-MM-DD HH:MM:SS"` in UTC. */
const nowUtc = () => new Date().toISOString().slice(0, 19).replace('T', ' ');

/** The mock "database": copies of the starting jobs, newest first. */
let jobs: Job[] = mockJobs.map((j) => ({ ...j }));

/** The mock `videos/` folder. Uploads only add the name, so they show the sample video. */
let videos = [...mockVideoList];

/** Puts the jobs and videos back to the starting mock data, so each test starts the same. */
export function resetMockJobs() {
  videos = [...mockVideoList];
  jobs = mockJobs.map((j) => ({ ...j }));
}

/** When each running mock job started, in milliseconds. */
const startTimes = new Map<string, number>();

/** How far along a mock job is, or `undefined` if it isn't running. */
function progressOf(job: Job): JobProgress | undefined {
  const started = startTimes.get(job.id);
  if (job.status !== 'processing' || started === undefined) return undefined;
  const elapsed = Date.now() - started;
  return {
    percent: Math.min(99, Math.floor((elapsed / MOCK_PROCESSING_MS) * 100)),
    secondsRemaining: Math.max(1, Math.ceil((MOCK_PROCESSING_MS - elapsed) / 1000)),
    jobsRunning: jobs.filter((j) => j.status === 'processing').length,
  };
}

/** A copy of a job, with its progress. */
const copyJob = (job: Job): Job => ({ ...job, progress: progressOf(job) });

const findJob = (id: string) => jobs.find((j) => j.id === id);

/**
 * {@link Api} implementation that uses local mock data instead of the server.
 * Returns copies of jobs, so callers can't change the mock data by accident.
 */
export const mockApi: Api = {
  getVideos: () => delay([...videos]),

  async uploadVideo(file, onProgress, signal) {
    for (let percent = 0; percent <= 100; percent += 20) {
      onProgress(percent);
      await delay(null);
      if (signal.aborted) throw new Error('Upload canceled');
    }
    if (videos.includes(file.name)) throw new Error(`Upload failed: There is already a video named ${file.name}.`);
    videos = [...videos, file.name];
    return file.name;
  },

  getJobs: () => delay(jobs.map(copyJob)),

  getJob: (jobId) => {
    const job = findJob(jobId);
    return delay(job ? copyJob(job) : null);
  },

  async startProcessing(fileName, targetColor, threshold) {
    if (!videos.includes(fileName)) throw new Error(`Video not found: ${fileName}`);
    const job: Job = {
      id: crypto.randomUUID(),
      fileName,
      targetColor,
      threshold,
      status: 'processing',
      createdAt: nowUtc(),
    };
    jobs = [job, ...jobs];
    startTimes.set(job.id, Date.now());
    setTimeout(() => {
      job.status = 'done';
    }, MOCK_PROCESSING_MS);
    return delay(job.id);
  },

  async getJobStatus(jobId) {
    const job = findJob(jobId);
    if (!job) throw new Error('Job ID not found');
    if (job.status === 'done') return delay({ status: 'done' as const, result: MOCK_RESULT_URL });
    if (job.status === 'error') return delay({ status: 'error' as const, error: 'Error processing video' });
    return delay({ status: 'processing' as const, progress: progressOf(job) });
  },

  async getLiveRows(jobId, from) {
    const job = findJob(jobId);
    if (!job) throw new Error('Job ID not found');
    const csv = await (await fetch(MOCK_RESULT_URL)).text();
    const end = Math.floor((csv.length * (progressOf(job)?.percent ?? 100)) / 100);
    // only whole rows, like the server
    return delay(csv.slice(from, csv.lastIndexOf('\n', end) + 1));
  },

  async getResultCsv(jobId) {
    const job = findJob(jobId);
    if (!job || job.status !== 'done') throw new Error('Result not available for this job');
    const res = await fetch(MOCK_RESULT_URL);
    return res.text();
  },

  async deleteJob(jobId) {
    await delay(null);
    jobs = jobs.filter((j) => j.id !== jobId);
  },

  checkHealth: () => delay(true),

  videoUrl: () => MOCK_VIDEO_URL,
  thumbnailUrl: () => MOCK_THUMBNAIL_URL,
  resultUrl: () => MOCK_RESULT_URL,
};
