import { useCallback, useEffect, useRef, useState } from 'react';
import { applyColorMatch, fitColorMatch, type ColorMatch } from '../lib/colorMatch';
import { readPixels } from '../lib/pixels';

/**
 * Plays a video on the preview page and hands over its frames as pixels, with their colors
 * converted to what the processor sees (see `lib/colorMatch.ts`).
 *
 * A new frame is only read after `frameDone` is called for the last one, so a slow computer
 * skips frames instead of falling behind.
 *
 * @returns
 * - `videoRef`: ref for the `<video>` element
 * - `prepare`: call when the video's first frame has loaded, and when the server's first frame has
 * - `ready`: true once the video can be played
 * - `frame`: the current frame, or `null` until the user plays or moves the video
 * - `frameDone`: call when `frame` has been analyzed
 * - `time`, `duration`: in seconds
 * - `seek`: jumps to a time
 */
export function usePreviewVideo() {
  const videoRef = useRef<HTMLVideoElement>(null);
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const matchRef = useRef<ColorMatch | null>(null);
  const busy = useRef(false);
  const [ready, setReady] = useState(false);
  const [started, setStarted] = useState(false);
  const [frame, setFrame] = useState<ImageData | null>(null);
  const [time, setTime] = useState(0);
  const [duration, setDuration] = useState(0);

  const prepare = (firstFrame: ImageData | null) => {
    const video = videoRef.current;
    if (!firstFrame || !video || video.readyState < HTMLMediaElement.HAVE_CURRENT_DATA || matchRef.current) return;
    const pixels = readPixels(video);
    if (!pixels || pixels.width !== firstFrame.width || pixels.height !== firstFrame.height) return;
    matchRef.current = fitColorMatch(pixels.data, firstFrame.data);
    setDuration(video.duration);
    setReady(matchRef.current !== null && Number.isFinite(video.duration));
  };

  // Check for a new frame on every screen refresh
  useEffect(() => {
    if (!started) return;
    let raf = 0;
    let lastTime = -1;
    canvasRef.current ??= document.createElement('canvas');
    const canvas = canvasRef.current;
    const loop = () => {
      raf = requestAnimationFrame(loop);
      const video = videoRef.current;
      if (!video || !matchRef.current || busy.current || video.seeking || video.currentTime === lastTime) return;
      const pixels = readPixels(video, canvas);
      if (!pixels) return;
      lastTime = video.currentTime;
      busy.current = true;
      applyColorMatch(pixels.data, matchRef.current);
      setFrame(pixels);
      setTime(lastTime);
    };
    loop();
    return () => {
      cancelAnimationFrame(raf);
      busy.current = false;
    };
  }, [started]);

  const frameDone = useCallback(() => {
    busy.current = false;
  }, []);

  const togglePlay = () => {
    const video = videoRef.current;
    if (!video) return;
    setStarted(true);
    if (video.paused) void video.play().catch(() => {});
    else video.pause();
  };

  const seek = (seconds: number) => {
    if (!videoRef.current) return;
    setStarted(true);
    videoRef.current.currentTime = seconds;
    setTime(seconds);
  };

  return { videoRef, prepare, ready, frame, frameDone, time, duration, togglePlay, seek };
}
