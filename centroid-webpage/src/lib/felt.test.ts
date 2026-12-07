import { describe, expect, it } from 'vitest';
import { analyzeFrame } from './centroid';
import { analyzePoolFrame, hasTable } from './felt';

const FELT = [0, 140, 10];
const WHITE = [255, 255, 255];
const PINK = [238, 80, 104];

/** A width x height frame, colored by a function of (x, y). */
function frame(width: number, height: number, color: (x: number, y: number) => number[]) {
  const data = new Uint8ClampedArray(width * height * 4);
  for (let y = 0; y < height; y++) for (let x = 0; x < width; x++) data.set([...color(x, y), 255], (y * width + x) * 4);
  return data;
}

describe('hasTable', () => {
  it('needs at least a tenth of the frame to be green felt', () => {
    expect(hasTable(frame(10, 10, (_, y) => (y === 0 ? FELT : PINK)))).toBe(true);
    expect(hasTable(frame(10, 10, (x, y) => (y === 0 && x < 9 ? FELT : PINK)))).toBe(false);
  });
});

describe('analyzing a frame', () => {
  // a big white scoreboard at the top, felt below it, and a small white ball on the felt
  const pool = frame(20, 20, (x, y) => (y < 5 ? WHITE : x === 10 && y === 12 ? WHITE : FELT));

  it('only tracks what is on the felt when there is a table', () => {
    expect(analyzePoolFrame(pool, 20, 20, '#FFFFFF', 50).largest).toEqual({ x: 10, y: 12 });
  });

  it('tracks anything without the felt filter', () => {
    expect(analyzeFrame(pool, 20, 20, '#FFFFFF', 50).largest).toEqual({ x: 9, y: 2 });
  });
});
