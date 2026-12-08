import type { Api, Job, JobStatusResponse } from './types';

/**
 * @file The real API client: talks to the Spring Boot backend.
 * In development, Vite forwards `/api` to http://localhost:8080 (see `vite.config.ts`),
 * so these are same-origin requests and need no CORS setup.
 */

const enc = encodeURIComponent;

/**
 * Fetches a URL and parses the response as JSON.
 * @throws Error if the response status isn't 2xx
 */
async function getJson<T>(url: string): Promise<T> {
  const res = await fetch(url);
  if (!res.ok) throw new Error(`${url} returned ${res.status}`);
  return (await res.json()) as T;
}

/** {@link Api} implementation that calls the backend over HTTP. */
export const realApi: Api = {
  getVideos: () => getJson<string[]>('/api/videos'),

  // XMLHttpRequest instead of fetch, because fetch can't report upload progress
  uploadVideo: (file, onProgress, signal) =>
    new Promise((resolve, reject) => {
      const xhr = new XMLHttpRequest();
      xhr.open('POST', '/api/videos');
      xhr.upload.onprogress = (e) => {
        if (e.lengthComputable) onProgress(Math.floor((e.loaded / e.total) * 100));
      };
      xhr.onload = () => {
        // the server sends {"fileName"} on success and {"error"} on failure
        let body: { fileName?: string; error?: string } = {};
        try {
          body = JSON.parse(xhr.responseText) as typeof body;
        } catch {
          // not JSON, e.g. the proxy's error page: use the status below
        }
        if (xhr.status === 201 && body.fileName) resolve(body.fileName);
        else reject(new Error(`Upload failed: ${body.error ?? `server returned ${xhr.status}`}`));
      };
      xhr.onerror = () => reject(new Error("Upload failed: couldn't reach the server."));
      xhr.onabort = () => reject(new Error('Upload canceled'));
      signal.addEventListener('abort', () => xhr.abort());

      const form = new FormData();
      form.append('file', file);
      xhr.send(form);
    }),

  getJobs: () => getJson<Job[]>('/api/jobs'),

  async getJob(jobId) {
    const res = await fetch(`/api/jobs/${enc(jobId)}`);
    // 404 = no such job, 400 = not even a valid job ID; both mean "not found" to the page
    if (res.status === 404 || res.status === 400) return null;
    if (!res.ok) throw new Error(`Job lookup returned ${res.status}`);
    return (await res.json()) as Job;
  },

  async startProcessing(fileName, targetColor, threshold) {
    const params = new URLSearchParams({ targetColor, threshold: String(threshold) });
    const res = await fetch(`/api/process/${enc(fileName)}?${params}`, { method: 'POST' });
    // the server sends {"jobId"} on success and {"error"} on failure
    const body = (await res.json().catch(() => ({}))) as { jobId?: string; error?: string };
    if (!res.ok || !body.jobId) throw new Error(body.error ?? `Server returned ${res.status}`);
    return body.jobId;
  },

  getJobStatus: (jobId) => getJson<JobStatusResponse>(`/api/process/${enc(jobId)}/status`),

  async getLiveRows(jobId, from) {
    const res = await fetch(`/api/process/${enc(jobId)}/rows?from=${from}`);
    if (!res.ok) throw new Error(`Live rows returned ${res.status}`);
    return res.text();
  },

  async getResultCsv(jobId) {
    const res = await fetch(`/api/result/${enc(jobId)}`);
    if (!res.ok) throw new Error(`Result returned ${res.status}`);
    return res.text();
  },

  async deleteJob(jobId) {
    const res = await fetch(`/api/jobs/${enc(jobId)}`, { method: 'DELETE' });
    // 404 = already deleted (maybe in another tab), which is what the user wanted
    if (res.ok || res.status === 404) return;
    const body = (await res.json().catch(() => ({}))) as { error?: string };
    throw new Error(body.error ?? `Server returned ${res.status}`);
  },

  async checkHealth() {
    try {
      return (await fetch('/api/health')).ok;
    } catch {
      // network error: the server isn't running
      return false;
    }
  },

  videoUrl: (fileName) => `/api/video/${enc(fileName)}`,
  thumbnailUrl: (fileName) => `/api/thumbnail/${enc(fileName)}`,
  resultUrl: (jobId) => `/api/result/${enc(jobId)}`,
};
