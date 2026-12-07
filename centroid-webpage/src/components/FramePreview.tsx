import { useEffect, useRef, useState, type MouseEvent } from 'react';
import { useTheme } from '../hooks/useTheme';
import { analyzePoolFrame } from '../lib/felt';
import { paintBinary } from '../lib/drawing';
import { averageColorAt, clickToPixel, readImagePixels } from '../lib/pixels';
import type { PreviewStats } from '../lib/previewHint';

interface Props {
  /** URL of the video's first frame. */
  thumbnailUrl: string;
  /** Target color, `"#RRGGBB"`. */
  color: string;
  /** Maximum color distance for a pixel to match (0–441). */
  threshold: number;
  /** Called with `"#RRGGBB"` when the user clicks a spot on the first frame. */
  onPickColor: (hex: string) => void;
  /**
   * Called with the results every time the preview is recalculated. Pass a stable
   * function (a state setter or `useCallback`), or the preview recalculates every render.
   */
  onStats: (stats: PreviewStats) => void;
  /** Called once with the frame's pixels after it loads (used to pick the preset colors). */
  onFrameLoaded: (rgba: Uint8ClampedArray) => void;
}

/**
 * Shows the video's first frame next to its binarized (black-and-white) version.
 *
 * The binarized image is recalculated at full size whenever the color or threshold
 * changes, using the same logic as the pool processor (see `lib/felt.ts`): only matching
 * pixels on the table's felt are kept, so the scoreboard, logos and pockets don't show up.
 * An orange dot (a hollow ring in the pool theme) marks the centroid of the largest group. Clicking the first frame picks
 * the color under the cursor.
 */
const FramePreview = ({ thumbnailUrl, color, threshold, onPickColor, onStats, onFrameLoaded }: Props) => {
  const [frame, setFrame] = useState<ImageData | null>(null);
  const [failed, setFailed] = useState(false);
  const hollow = useTheme() === 'pool';
  const imgRef = useRef<HTMLImageElement>(null);
  const binaryRef = useRef<HTMLCanvasElement>(null);

  // When the thumbnail has loaded, read its pixels once
  const handleLoad = () => {
    if (!imgRef.current) return;
    const pixels = readImagePixels(imgRef.current);
    if (!pixels) return;
    setFrame(pixels);
    onFrameLoaded(pixels.data);
  };

  // Re-run the binarization whenever the frame, color, threshold or dot style changes.
  // requestAnimationFrame keeps dragging the slider smooth: at most one run per screen refresh.
  useEffect(() => {
    if (!frame) return;
    const raf = requestAnimationFrame(() => {
      const { width, height } = frame;
      const result = analyzePoolFrame(frame.data, width, height, color, threshold);
      if (binaryRef.current) paintBinary(binaryRef.current, result.binary, result.largest, hollow);
      onStats({
        matchingPercent: (result.matchingPixels / (width * height)) * 100,
        groups: result.groups.length,
        largest: result.largest,
      });
    });
    return () => cancelAnimationFrame(raf);
  }, [frame, color, threshold, hollow, onStats]);

  // Clicking the original frame picks the color under the cursor
  const pickColor = (e: MouseEvent<HTMLButtonElement>) => {
    if (!frame) return;
    const { x, y } = clickToPixel(e.clientX, e.clientY, e.currentTarget.getBoundingClientRect(), frame.width, frame.height);
    const hex = averageColorAt(frame, x, y);
    if (hex) onPickColor(hex);
  };

  if (failed) {
    return (
      <div className="notice notice--error" role="alert">
        Couldn't load the first frame of this video.
      </div>
    );
  }

  return (
    <div className="frame-pair">
      <figure className="frame">
        <button type="button" className="frame__pick" onClick={pickColor} disabled={!frame} aria-label="Pick the target color from the first frame">
          <img ref={imgRef} src={thumbnailUrl} alt="First frame of the video" onLoad={handleLoad} onError={() => setFailed(true)} />
        </button>
        <figcaption className="muted small">First frame · click it to pick a color</figcaption>
      </figure>
      <figure className="frame">
        <canvas ref={binaryRef} className="frame__canvas" role="img" aria-label="Binarized frame: white pixels are close to the target color" />
        <figcaption className="muted small">Binarized, felt only · white = within the threshold and on the table · dot = largest group's centroid</figcaption>
      </figure>
    </div>
  );
};

export default FramePreview;
