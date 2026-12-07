import { describe, expect, it } from 'vitest';
import { nextLiveAction } from './livePlayback';

const rateFor = (lag: number, speed: number) => {
  const action = nextLiveAction(lag, speed);
  return action.type === 'play' ? action.rate : null;
};

describe('nextLiveAction', () => {
  it("plays at the processor's speed when it's the right distance behind", () => {
    expect(rateFor(0.6 * 1.2, 0.6)).toBeCloseTo(0.6);
  });

  it('speeds up when behind and slows down when close', () => {
    expect(rateFor(2, 0.6)).toBeGreaterThan(0.6);
    expect(rateFor(0.2, 0.6)).toBeLessThan(0.6);
  });

  it("pauses when it has caught up, so it never shows a frame that isn't processed", () => {
    expect(nextLiveAction(0, 0.6)).toEqual({ type: 'pause' });
  });

  it('jumps ahead when far behind', () => {
    expect(nextLiveAction(60, 0.6)).toEqual({ type: 'seek' });
  });

  it('stays within the speeds browsers allow', () => {
    expect(rateFor(0.1, 0.001)).toBe(0.0625);
    expect(rateFor(14, 3)).toBe(4);
  });
});
