import { useEffect, useMemo, useRef, useState } from 'react';
import { useLiveRows } from '../hooks/useLiveRows';
import { useTheme } from '../hooks/useTheme';
import { isMatch, matchedSegments, rowIndexAt } from '../lib/csv';
import { drawTrack } from '../lib/drawing';
import { nextLiveAction } from '../lib/livePlayback';

interface Props {
  /** A job that's still processing. */
  jobId: string;
  /** URL of its video. */
  src: string;
}

/** The processor's speed is measured over this many milliseconds. */
const SPEED_WINDOW_MS = 5000;

/**
 * Shows a job's video while it's being processed, about a second behind the processor and at
 * the processor's speed, with the path so far and the ball's current position drawn on top.
 * The positions are the processor's real results, read from its CSV as it's written.
 */
const LiveView = ({ jobId, src }: Props) => {
  const rows = useLiveRows(jobId);
  const segments = useMemo(() => matchedSegments(rows), [rows]);
  const hollow = useTheme() === 'pool';
  const videoRef = useRef<HTMLVideoElement>(null);
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const arrivals = useRef<Array<{ at: number; seconds: number }>>([]);
  const [time, setTime] = useState(0);
  const [failed, setFailed] = useState(false);

  // Remember when rows arrived, to measure how fast the video is being processed
  const processed = rows.length > 0 ? rows[rows.length - 1].seconds : null;
  useEffect(() => {
    if (processed === null) return;
    const list = arrivals.current;
    list.push({ at: performance.now(), seconds: processed });
    while (list.length > 2 && list[0].at < performance.now() - SPEED_WINDOW_MS) list.shift();
  }, [processed]);

  // Keep the video just behind the processor
  useEffect(() => {
    const timer = setInterval(() => {
      const video = videoRef.current;
      const list = arrivals.current;
      if (!video || list.length === 0 || video.readyState < HTMLMediaElement.HAVE_METADATA || video.seeking) return;
      const first = list[0];
      const last = list[list.length - 1];
      const speed = last.at > first.at ? ((last.seconds - first.seconds) * 1000) / (last.at - first.at) : 0.5;
      const action = nextLiveAction(last.seconds - video.currentTime, speed);
      if (action.type === 'seek') video.currentTime = Math.max(0, last.seconds - speed);
      else if (action.type === 'pause') video.pause();
      else {
        video.playbackRate = action.rate;
        if (video.paused) void video.play().catch(() => {});
      }
    }, 100);
    return () => clearInterval(timer);
  }, []);

  // Draw on every screen refresh so the marker moves smoothly
  useEffect(() => {
    let raf = 0;
    const loop = () => {
      if (videoRef.current && canvasRef.current) {
        drawTrack(canvasRef.current, videoRef.current, rows, segments, hollow);
        setTime(videoRef.current.currentTime);
      }
      raf = requestAnimationFrame(loop);
    };
    loop();
    return () => cancelAnimationFrame(raf);
  }, [rows, segments, hollow]);

  const row = rows[rowIndexAt(rows, time)];

  return (
    <div className="player live" role="group" aria-label="Live view">
      {failed ? (
        <div className="player__error">This video can't be played in the browser, but it's still being processed.</div>
      ) : (
        <div className="player__frame">
          <video ref={videoRef} src={src} muted playsInline preload="auto" onError={() => setFailed(true)} />
          <canvas ref={canvasRef} className="overlay-canvas" aria-hidden="true" />
        </div>
      )}
      <div className="readout mono">
        {row
          ? `t ${row.seconds.toFixed(1)}s · ${isMatch(row) ? `x ${row.x} · y ${row.y}` : 'no match in this frame'}${row.hits !== undefined ? ` · hits ${row.hits}` : ''}${row.shots !== undefined ? ` · shots ${row.shots}` : ''}`
          : 'Waiting for the first frames…'}
      </div>
    </div>
  );
};

export default LiveView;
