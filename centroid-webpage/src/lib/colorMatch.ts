/**
 * @file Makes video frames from the browser match the colors the Java processor sees.
 *
 * Browsers and JavaCV turn a video's YUV colors into RGB with slightly different formulas, so
 * the same felt can be (0, 119, 6) in Chrome but (1, 136, 7) in Java. That's enough to change
 * which pixels match. Both formulas are linear, so a 3×4 matrix can convert one to the other.
 * It's worked out from the first frame, which is available from both.
 */

/** For each output channel (r, g, b): how much to take of the input's r, g and b, plus a constant. */
export type ColorMatch = number[][];

/** Solves 4 linear equations (Gauss-Jordan elimination), or returns `null` if there's no single answer. */
function solve(a: number[][], y: number[]): number[] | null {
  const m = a.map((row, i) => [...row, y[i]]);
  for (let i = 0; i < 4; i++) {
    let pivot = i;
    for (let j = i + 1; j < 4; j++) if (Math.abs(m[j][i]) > Math.abs(m[pivot][i])) pivot = j;
    if (Math.abs(m[pivot][i]) < 1e-6) return null;
    [m[i], m[pivot]] = [m[pivot], m[i]];
    for (let j = 0; j < 4; j++) {
      if (j === i) continue;
      const f = m[j][i] / m[i][i];
      for (let k = i; k < 5; k++) m[j][k] -= f * m[i][k];
    }
  }
  return m.map((row, i) => row[4] / row[i]);
}

/**
 * Finds the matrix that best turns `from`'s colors into `to`'s (least squares).
 *
 * @param from the frame as the browser shows it, RGBA
 * @param to the same frame from the server, RGBA
 * @returns the matrix, or `null` if the frame has too few different colors to tell
 */
export function fitColorMatch(from: Uint8ClampedArray, to: Uint8ClampedArray): ColorMatch | null {
  const a = [0, 1, 2, 3].map(() => [0, 0, 0, 0]);
  const y = [0, 1, 2].map(() => [0, 0, 0, 0]);
  for (let p = 0; p < from.length; p += 4) {
    const input = [from[p], from[p + 1], from[p + 2], 1];
    for (let r = 0; r < 4; r++) {
      for (let c = 0; c < 4; c++) a[r][c] += input[r] * input[c];
      for (let ch = 0; ch < 3; ch++) y[ch][r] += input[r] * to[p + ch];
    }
  }
  const rows = y.map((v) => solve(a, v));
  return rows.every((r) => r !== null) ? (rows as ColorMatch) : null;
}

/** Converts every pixel with the matrix, in place. */
export function applyColorMatch(rgba: Uint8ClampedArray, [r, g, b]: ColorMatch) {
  const [rr, rg, rb, r1] = r;
  const [gr, gg, gb, g1] = g;
  const [br, bg, bb, b1] = b;
  for (let p = 0; p < rgba.length; p += 4) {
    const x = rgba[p];
    const y = rgba[p + 1];
    const z = rgba[p + 2];
    rgba[p] = rr * x + rg * y + rb * z + r1;
    rgba[p + 1] = gr * x + gg * y + gb * z + g1;
    rgba[p + 2] = br * x + bg * y + bb * z + b1;
  }
}
