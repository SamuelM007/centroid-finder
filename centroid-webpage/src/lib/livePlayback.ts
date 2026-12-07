/** What the live view's video should do next. */
export type LiveAction = { type: 'seek' } | { type: 'pause' } | { type: 'play'; rate: number };

/** Slowest and fastest playback speeds the live view uses. Browsers don't allow slower than 1/16. */
const MIN_RATE = 0.0625;
const MAX_RATE = 4;

/** How far behind the processor the video aims to be, in real seconds. New rows arrive about twice a second. */
const TARGET_DELAY = 1.2;

/**
 * Keeps the live view's video playing smoothly just behind the processor: at the processor's own
 * speed, a little faster when it's too far behind and slower when it's catching up.
 *
 * @param lag how far the video is behind the last processed frame, in seconds of video
 * @param speed how many seconds of video are processed per second
 */
export function nextLiveAction(lag: number, speed: number): LiveAction {
  const targetLag = Math.max(0.1, speed * TARGET_DELAY);
  // too far behind (the live view was just opened, or the tab was in the background)
  if (lag > Math.max(3, targetLag * 5) || lag < -1) return { type: 'seek' };
  if (lag <= 0.03) return { type: 'pause' };
  const rate = speed * (0.5 + 0.5 * (lag / targetLag));
  return { type: 'play', rate: Math.min(MAX_RATE, Math.max(MIN_RATE, rate)) };
}
