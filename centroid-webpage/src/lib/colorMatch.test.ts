import { describe, expect, it } from 'vitest';
import { applyColorMatch, fitColorMatch } from './colorMatch';

const COLORS = [
  [10, 20, 30],
  [200, 40, 60],
  [30, 180, 50],
  [90, 60, 220],
  [120, 120, 120],
  [220, 210, 150],
];
const rgba = (colors: number[][]) => new Uint8ClampedArray(colors.flatMap((c) => [...c, 255]));

describe('color match', () => {
  it('learns a color conversion and applies it', () => {
    const from = rgba(COLORS);
    const to = rgba(COLORS.map(([r, g, b]) => [0.9 * r + 0.05 * g + 2, 0.1 * r + 0.8 * g + 1, 0.95 * b + 0.02 * g]));
    const match = fitColorMatch(from, to);
    expect(match).not.toBeNull();
    applyColorMatch(from, match!);
    // within 1, because pixels are whole numbers
    from.forEach((v, i) => expect(Math.abs(v - to[i])).toBeLessThanOrEqual(1));
  });

  it("returns null when there aren't enough colors to tell", () => {
    const gray = rgba([[50, 50, 50], [50, 50, 50], [50, 50, 50], [50, 50, 50]]);
    expect(fitColorMatch(gray, gray)).toBeNull();
  });
});
