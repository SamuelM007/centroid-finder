import { describe, expect, it } from 'vitest';
import { fitContain } from './drawing';

describe('fitContain', () => {
  it('fills the box exactly when the shapes match', () => {
    expect(fitContain(408, 360, 816, 720)).toEqual({ scale: 0.5, offsetX: 0, offsetY: 0 });
  });

  it('centers a nearly square video in a wide box, with bars on the sides', () => {
    // 816x720 shown in a 1000x360 box: limited by height, so scale 0.5 -> 408 wide
    expect(fitContain(1000, 360, 816, 720)).toEqual({ scale: 0.5, offsetX: 296, offsetY: 0 });
  });

  it('centers a wide video in a tall box, with bars on the top and bottom', () => {
    // 1600x900 shown in an 800x800 box: limited by width, so scale 0.5 -> 450 tall
    expect(fitContain(800, 800, 1600, 900)).toEqual({ scale: 0.5, offsetX: 0, offsetY: 175 });
  });
});
