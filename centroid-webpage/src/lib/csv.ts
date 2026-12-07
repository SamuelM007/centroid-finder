/**
 * @file Reading and summarizing the processor's output CSV.
 * The processor writes one `seconds,x,y` row per frame, with `-1,-1` when nothing matched.
 * The pool processor adds a fourth column, `TOP`, `BOTTOM` or `UNKNOWN`: the half of the table the ball is in,
 * a fifth: how many times the cue ball has hit another ball so far, and a sixth: how many shots have been played so far.
 */

/** One frame of the tracking result. */
export interface TrackRow {
  /** Time of the frame in the video, in seconds. */
  seconds: number;
  /** Centroid x in video pixels, or -1 when nothing matched. */
  x: number;
  /** Centroid y in video pixels, or -1 when nothing matched. */
  y: number;
  /** Half of the table the ball is in (`TOP`, `BOTTOM` or `UNKNOWN`). Only in the pool processor's CSV. */
  side?: string;
  /** How many times the cue ball has hit another ball up to this frame. Only in the pool processor's CSV. */
  hits?: number;
  /** How many shots have been played up to this frame. Only in the pool processor's CSV. */
  shots?: number;
}

/** True if the object was found in this frame (the row isn't `-1,-1`). */
export const isMatch = (r: TrackRow) => !(r.x === -1 && r.y === -1);

/**
 * Parses the processor's CSV text into rows. Skips blank lines, a header line, and
 * anything else that isn't three numbers. Handles Windows (`\r\n`) line endings.
 */
export function parseTrackCsv(text: string): TrackRow[] {
  const rows: TrackRow[] = [];
  for (const line of text.split(/\r?\n/)) {
    const parts = line.trim().split(',');
    if (parts.length < 3) continue;
    const [seconds, x, y] = parts.slice(0, 3).map(Number);
    // skips a header line or anything else that isn't numeric
    if ([seconds, x, y].some((n) => Number.isNaN(n))) continue;
    const row: TrackRow = { seconds, x, y };
    // the pool processor's fourth column: which half of the table the ball is in
    if (parts.length >= 4 && parts[3] !== '') row.side = parts[3];
    // the pool processor's fifth column: hits so far
    if (parts.length >= 5 && parts[4] !== '' && !Number.isNaN(Number(parts[4]))) row.hits = Number(parts[4]);
    // the pool processor's sixth column: shots so far
    if (parts.length >= 6 && parts[5] !== '' && !Number.isNaN(Number(parts[5]))) row.shots = Number(parts[5]);
    rows.push(row);
  }
  return rows;
}

/**
 * Finds the row for a moment in the video, using binary search.
 *
 * @param rows rows in time order
 * @param t time in seconds
 * @returns index of the last row at or before `t`, or -1 if `t` is before the first row
 */
export function rowIndexAt(rows: TrackRow[], t: number): number {
  let lo = 0;
  let hi = rows.length - 1;
  let found = -1;
  while (lo <= hi) {
    const mid = (lo + hi) >> 1;
    if (rows[mid].seconds <= t) {
      found = mid;
      lo = mid + 1;
    } else {
      hi = mid - 1;
    }
  }
  return found;
}

/**
 * Splits the rows into runs of consecutive matched frames. Used to draw the tracked path
 * as separate lines, so no line is drawn across a stretch where the object wasn't found.
 */
export function matchedSegments(rows: TrackRow[]): TrackRow[][] {
  const segments: TrackRow[][] = [];
  let current: TrackRow[] = [];
  for (const r of rows) {
    if (isMatch(r)) {
      current.push(r);
    } else if (current.length > 0) {
      segments.push(current);
      current = [];
    }
  }
  if (current.length > 0) segments.push(current);
  return segments;
}

/** The numbers shown in the results page's Summary card. */
export interface TrackSummary {
  /** Total number of frames (rows). */
  frames: number;
  /** Frames where the object was found. */
  matched: number;
  /** Frames where it wasn't (`-1,-1`). */
  noMatch: number;
  /** Share of frames where it was found, as a whole number from 0 to 100. */
  trackedPercent: number;
  /** Time of the last row, in seconds. */
  duration: number;
}

/** Counts frames, matches and duration for the Summary card. All zeros for an empty CSV. */
export function summarizeTrack(rows: TrackRow[]): TrackSummary {
  const matched = rows.filter(isMatch).length;
  return {
    frames: rows.length,
    matched,
    noMatch: rows.length - matched,
    trackedPercent: rows.length ? Math.round((matched / rows.length) * 100) : 0,
    duration: rows.length ? rows[rows.length - 1].seconds : 0,
  };
}

/** How much of the time the ball spent in each half of the table. */
export interface SideSummary {
  /** Share of frames in the top half, as a whole number from 0 to 100. */
  topPercent: number;
  /** Share of frames in the bottom half, as a whole number from 0 to 100. */
  bottomPercent: number;
}

/**
 * Works out what share of the time the ball was in the top and bottom halves of the table.
 * Only frames where the side is known (`TOP` or `BOTTOM`) are counted.
 *
 * @returns the percentages, or `null` if the CSV has no side column (not from the pool processor)
 */
export function summarizeSides(rows: TrackRow[]): SideSummary | null {
  const top = rows.filter((r) => r.side === 'TOP').length;
  const bottom = rows.filter((r) => r.side === 'BOTTOM').length;
  if (top + bottom === 0) return null;
  const topPercent = Math.round((top / (top + bottom)) * 100);
  return { topPercent, bottomPercent: 100 - topPercent };
}

/**
 * How many times the cue ball hit another ball over the whole video: the hit count on the last row.
 *
 * @returns the number of hits, or `null` if the CSV has no hits column (not from the pool processor)
 */
export function totalHits(rows: TrackRow[]): number | null {
  for (let i = rows.length - 1; i >= 0; i--) {
    const hits = rows[i].hits;
    if (hits !== undefined) return hits;
  }
  return null;
}

/**
 * How many shots were played over the whole video: the shot count on the last row.
 *
 * @returns the number of shots, or `null` if the CSV has no shots column (not from the pool processor)
 */
export function totalShots(rows: TrackRow[]): number | null {
  for (let i = rows.length - 1; i >= 0; i--) {
    const shots = rows[i].shots;
    if (shots !== undefined) return shots;
  }
  return null;
}

/**
 * Finds the stretches of time where the object wasn't found. Shown as gray bands on the
 * position chart.
 *
 * @returns `[start, end]` pairs in seconds. A gap that runs to the end of the video ends at the last row.
 */
export function gapRanges(rows: TrackRow[]): Array<[number, number]> {
  const gaps: Array<[number, number]> = [];
  let start: number | null = null;
  for (const row of rows) {
    if (!isMatch(row)) {
      if (start === null) start = row.seconds;
    } else if (start !== null) {
      gaps.push([start, row.seconds]);
      start = null;
    }
  }
  if (start !== null) gaps.push([start, rows[rows.length - 1].seconds]);
  return gaps;
}
