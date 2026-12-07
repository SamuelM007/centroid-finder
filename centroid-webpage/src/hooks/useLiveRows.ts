import { useEffect, useState } from 'react';
import { api } from '../api';
import { parseTrackCsv, type TrackRow } from '../lib/csv';

/** How often new rows are requested, in milliseconds. */
const LIVE_POLL_MS = 500;

/**
 * Follows the CSV of a job that's still processing. Only asks for the rows it doesn't have yet.
 * Stops when the component unmounts.
 *
 * @returns every row so far
 */
export function useLiveRows(jobId: string): TrackRow[] {
  const [rows, setRows] = useState<TrackRow[]>([]);

  useEffect(() => {
    let cancelled = false;
    let timer: ReturnType<typeof setTimeout> | undefined;
    let received = 0;
    const load = async () => {
      let wait = LIVE_POLL_MS;
      try {
        const text = await api.getLiveRows(jobId, received);
        if (cancelled) return;
        if (text) {
          received += text.length;
          const added = parseTrackCsv(text);
          setRows((old) => [...old, ...added]);
        }
      } catch {
        // the page already says when the connection is lost; try again a bit later
        wait = LIVE_POLL_MS * 4;
      }
      if (!cancelled) timer = setTimeout(load, wait);
    };
    load();
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [jobId]);

  return rows;
}
