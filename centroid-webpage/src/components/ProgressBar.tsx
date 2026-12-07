import type { JobProgress } from '../api';
import { formatTimeLeft } from '../lib/format';

interface Props {
  /** The running job's progress. Until it's known, the bar just slides back and forth. */
  progress?: JobProgress;
  /** Smaller version for the Jobs table: leaves out the note about other videos. */
  compact?: boolean;
}

/**
 * Loading bar for a running job: how much of the video is done and the estimated time left.
 * When several videos are being processed at once, it says so, because each one takes longer.
 */
const ProgressBar = ({ progress, compact = false }: Props) => (
  // aria-live is off so screen readers don't read out every change
  <div className="stack stack--xs progress-block" aria-live="off">
    <div
      className="progress"
      role="progressbar"
      aria-label="Processing video"
      aria-valuemin={0}
      aria-valuemax={100}
      aria-valuenow={progress?.percent}
    >
      {progress ? (
        <div className="progress__bar progress__bar--known" style={{ width: `${progress.percent}%` }} />
      ) : (
        <div className="progress__bar" />
      )}
    </div>
    <div className="row-between small">
      <span className="strong">{progress ? `${progress.percent}%` : ''}</span>
      <span className="muted">{progress ? formatTimeLeft(progress.secondsRemaining) : 'Estimating time…'}</span>
    </div>
    {!compact && progress && progress.jobsRunning > 1 && (
      <p className="muted small">{progress.jobsRunning} videos are processing at once, so each one takes longer.</p>
    )}
  </div>
);

export default ProgressBar;
