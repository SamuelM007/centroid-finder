import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import ProgressBar from './ProgressBar';

describe('ProgressBar', () => {
  it('shows the percentage and time left', () => {
    render(<ProgressBar progress={{ percent: 42, secondsRemaining: 95, jobsRunning: 1 }} />);
    expect(screen.getByRole('progressbar')).toHaveAttribute('aria-valuenow', '42');
    expect(screen.getByText('42%')).toBeInTheDocument();
    expect(screen.getByText('About 2 min left')).toBeInTheDocument();
    expect(screen.queryByText(/at once/)).not.toBeInTheDocument();
  });

  it('says when several videos are processing at once', () => {
    render(<ProgressBar progress={{ percent: 10, secondsRemaining: 95, jobsRunning: 3 }} />);
    expect(screen.getByText('3 videos are processing at once, so each one takes longer.')).toBeInTheDocument();
  });

  it('has no percentage until the progress is known', () => {
    render(<ProgressBar />);
    expect(screen.getByRole('progressbar')).not.toHaveAttribute('aria-valuenow');
    expect(screen.getByText('Estimating time…')).toBeInTheDocument();
  });
});
