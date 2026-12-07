import type { BinaryImage, Coordinate } from './centroid';
import { isMatch, rowIndexAt, type TrackRow } from './csv';

/** Color of the centroid dot, on the preview and on the video overlay. */
const DOT_FILL = '#F97316';

/** Size of the hollow ring on the video, in screen pixels. Wide enough to fit around a ball. */
const RING_RADIUS = 12;

/**
 * Draws a black-and-white image onto a canvas at full size (white = `1`, black = `0`),
 * plus an orange dot (or ring) at the largest group's centroid when there is one.
 * Resizes the canvas to match the image.
 *
 * @param canvas the canvas to draw on
 * @param binary the image from {@link binarize}
 * @param largest centroid to mark; `(-1, -1)` draws no dot
 * @param hollow draw a see-through ring instead of a solid dot
 */
export function paintBinary(canvas: HTMLCanvasElement, binary: BinaryImage, largest: Coordinate, hollow = false) {
  const ctx = canvas.getContext('2d');
  if (!ctx) return;
  const { width, height, pixels } = binary;
  canvas.width = width;
  canvas.height = height;

  const out = ctx.createImageData(width, height);
  for (let i = 0; i < pixels.length; i++) {
    const v = pixels[i] ? 255 : 0;
    out.data[i * 4] = v;
    out.data[i * 4 + 1] = v;
    out.data[i * 4 + 2] = v;
    out.data[i * 4 + 3] = 255;
  }
  ctx.putImageData(out, 0, 0);

  if (largest.x !== -1) {
    const radius = Math.max(6, width / 80);
    if (hollow) {
      drawRing(ctx, largest.x, largest.y, radius, Math.max(3, width / 300));
      return;
    }
    ctx.beginPath();
    ctx.arc(largest.x, largest.y, radius, 0, Math.PI * 2);
    ctx.fillStyle = DOT_FILL;
    ctx.fill();
    ctx.lineWidth = Math.max(2, width / 400);
    ctx.strokeStyle = '#18181B';
    ctx.stroke();
  }
}

/**
 * Draws an orange ring with nothing inside it, so the object it marks stays visible.
 */
function drawRing(ctx: CanvasRenderingContext2D, x: number, y: number, radius: number, lineWidth: number) {
  ctx.beginPath();
  ctx.arc(x, y, radius, 0, Math.PI * 2);
  ctx.lineWidth = lineWidth;
  ctx.strokeStyle = DOT_FILL;
  ctx.stroke();
}

/**
 * Works out where a picture sits inside a box when it's fitted without stretching (CSS
 * `object-fit: contain`, the default for `<video>`): one scale for both directions, centered,
 * with equal bars on the sides or on the top and bottom.
 */
export function fitContain(boxW: number, boxH: number, contentW: number, contentH: number) {
  const scale = Math.min(boxW / contentW, boxH / contentH);
  return {
    scale,
    offsetX: (boxW - contentW * scale) / 2,
    offsetY: (boxH - contentH * scale) / 2,
  };
}

// Draws the whole tracked path, plus a dot (or a see-through ring, if hollow) at the centroid for the video's current time,
// on a canvas laid over the video. CSV coordinates are in video pixels, so they are
// scaled to the size the video is shown at.
export function drawTrack(canvas: HTMLCanvasElement, video: HTMLVideoElement, rows: TrackRow[], segments: TrackRow[][], hollow = false) {
  if (!video.videoWidth) return;
  const ctx = canvas.getContext('2d');
  if (!ctx) return;

  // match the canvas to the displayed video size (times the screen's pixel density, so it stays sharp)
  const dpr = window.devicePixelRatio || 1;
  const cw = video.clientWidth;
  const ch = video.clientHeight;
  if (canvas.width !== Math.round(cw * dpr) || canvas.height !== Math.round(ch * dpr)) {
    canvas.width = Math.round(cw * dpr);
    canvas.height = Math.round(ch * dpr);
  }
  ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
  ctx.clearRect(0, 0, cw, ch);

  // if the video has bars beside it, start drawing where the picture starts
  const { scale, offsetX, offsetY } = fitContain(cw, ch, video.videoWidth, video.videoHeight);
  ctx.translate(offsetX, offsetY);
  const sx = scale;
  const sy = scale;

  // the path, one line per run of frames where the object was found
  ctx.strokeStyle = 'rgba(253, 186, 116, 0.75)';
  ctx.lineWidth = 2;
  ctx.lineJoin = 'round';
  for (const seg of segments) {
    ctx.beginPath();
    seg.forEach((r, i) => (i === 0 ? ctx.moveTo(r.x * sx, r.y * sy) : ctx.lineTo(r.x * sx, r.y * sy)));
    ctx.stroke();
  }

  // the dot for the current frame
  const idx = rowIndexAt(rows, video.currentTime);
  const row = idx >= 0 ? rows[idx] : null;
  if (row && isMatch(row)) {
    if (hollow) {
      // erase the path inside the ring, so only the video shows through
      ctx.save();
      ctx.globalCompositeOperation = 'destination-out';
      ctx.beginPath();
      ctx.arc(row.x * sx, row.y * sy, RING_RADIUS, 0, Math.PI * 2);
      ctx.fill();
      ctx.restore();
      drawRing(ctx, row.x * sx, row.y * sy, RING_RADIUS, 3);
      return;
    }
    ctx.beginPath();
    ctx.arc(row.x * sx, row.y * sy, 8, 0, Math.PI * 2);
    ctx.fillStyle = DOT_FILL;
    ctx.fill();
    ctx.lineWidth = 3;
    ctx.strokeStyle = '#FFFFFF';
    ctx.stroke();
  }
}
