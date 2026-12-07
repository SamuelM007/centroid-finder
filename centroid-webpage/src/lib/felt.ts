import { binarize, findConnectedGroups, findLargestCentroid, hexToInt, type BinaryImage, type FrameAnalysis } from './centroid';

/**
 * @file TypeScript port of the pool processor's felt filter (`FeltFilter.java` and
 * `FeltImageGroupFinder.java`), so the preview shows what the pool processor will track:
 * only matching pixels on the table's green felt. The scoreboard, TV logos, pockets and
 * players next to the table are cleared, the same as in the real job.
 */

/** Felt must be found within this many pixels in each direction for a pixel to count as on the table. */
const MAX_FELT_DISTANCE = 40;

/** A video counts as showing a pool table when at least this fraction of its first frame is felt. */
const MIN_TABLE_FRACTION = 0.1;

/**
 * True if the pixel looks like green table felt. Same as `FeltFilter.isFelt` in Java.
 */
export function isFelt(r: number, g: number, b: number): boolean {
  return g > 60 && g > r + 40 && g > b + 40;
}

/**
 * True if a video's first frame shows a pool table. Same as `FeltFilter.hasTable` in Java: without
 * a table, the processor doesn't use the felt filter and tracks the color anywhere in the frame.
 *
 * @param rgba the first frame's pixels (`ImageData.data`)
 */
export function hasTable(rgba: Uint8ClampedArray): boolean {
  let felt = 0;
  for (let p = 0; p < rgba.length; p += 4) if (isFelt(rgba[p], rgba[p + 1], rgba[p + 2])) felt++;
  return felt >= MIN_TABLE_FRACTION * (rgba.length / 4);
}

/**
 * Clears (sets to 0) every matching pixel that doesn't have felt nearby on all four sides
 * (left, right, above and below). Same as `FeltFilter.keepOnlyFelt` in Java.
 *
 * @param rgba the frame's pixels (`ImageData.data`)
 * @param binary the binarized frame; changed in place
 * @returns the same binary image
 */
export function keepOnlyFelt(rgba: Uint8ClampedArray, binary: BinaryImage): BinaryImage {
  const { width, height, pixels } = binary;
  const size = width * height;

  const felt = new Uint8Array(size);
  for (let i = 0; i < size; i++) {
    const p = i * 4;
    if (isFelt(rgba[p], rgba[p + 1], rgba[p + 2])) felt[i] = 1;
  }

  // For every pixel, how far away the nearest felt is to the left, right, above and below
  const far = 1 << 29;
  const left = new Int32Array(size);
  const right = new Int32Array(size);
  const up = new Int32Array(size);
  const down = new Int32Array(size);

  for (let y = 0; y < height; y++) {
    let last = far;
    for (let x = 0; x < width; x++) {
      const i = y * width + x;
      last = felt[i] ? 0 : last + 1;
      left[i] = last;
    }
    last = far;
    for (let x = width - 1; x >= 0; x--) {
      const i = y * width + x;
      last = felt[i] ? 0 : last + 1;
      right[i] = last;
    }
  }
  for (let x = 0; x < width; x++) {
    let last = far;
    for (let y = 0; y < height; y++) {
      const i = y * width + x;
      last = felt[i] ? 0 : last + 1;
      up[i] = last;
    }
    last = far;
    for (let y = height - 1; y >= 0; y--) {
      const i = y * width + x;
      last = felt[i] ? 0 : last + 1;
      down[i] = last;
    }
  }

  for (let i = 0; i < size; i++) {
    if (pixels[i] === 1) {
      const onFelt =
        left[i] <= MAX_FELT_DISTANCE &&
        right[i] <= MAX_FELT_DISTANCE &&
        up[i] <= MAX_FELT_DISTANCE &&
        down[i] <= MAX_FELT_DISTANCE;
      if (!onFelt) pixels[i] = 0;
    }
  }
  return binary;
}

/**
 * Runs the pool processor's pipeline on one frame: binarize, keep only pixels on the felt,
 * find connected groups, take the largest group's centroid. Same as `FeltImageGroupFinder`
 * plus `CentroidTracker` in Java.
 *
 * @param rgba pixel data from a canvas (`ImageData.data`)
 * @param width frame width in pixels
 * @param height frame height in pixels
 * @param targetHex the color to look for, e.g. `"#F5FBD7"`
 * @param threshold maximum color distance for a pixel to match (0–441)
 */
export function analyzePoolFrame(rgba: Uint8ClampedArray, width: number, height: number, targetHex: string, threshold: number): FrameAnalysis {
  const binary = keepOnlyFelt(rgba, binarize(rgba, width, height, hexToInt(targetHex), threshold));
  const groups = findConnectedGroups(binary);
  let matchingPixels = 0;
  for (const v of binary.pixels) matchingPixels += v;
  return { binary, groups, largest: findLargestCentroid(groups), matchingPixels };
}
