import { useState } from 'react';
import { api, type Job } from '../api';
import ConfirmDialog from './ConfirmDialog';

interface Props {
  /** The job to delete. */
  job: Job;
  /** Called after the job has been deleted. */
  onDeleted: () => void;
  onCancel: () => void;
}

/** "Are you sure?" pop-up that deletes a job when confirmed. If that fails, it stays open with the error. */
const DeleteJobDialog = ({ job, onDeleted, onCancel }: Props) => {
  const [deleting, setDeleting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const confirm = async () => {
    setDeleting(true);
    setError(null);
    try {
      await api.deleteJob(job.id);
      onDeleted();
    } catch (e: unknown) {
      setError(e instanceof Error ? e.message : "Couldn't delete the job");
      setDeleting(false);
    }
  };

  return (
    <ConfirmDialog
      title="Are you sure?"
      confirmLabel={deleting ? 'Deleting…' : 'Delete job'}
      busy={deleting}
      error={error}
      onConfirm={confirm}
      onCancel={onCancel}
    >
      {job.status === 'processing' ? 'This stops and deletes' : 'This deletes'} job {job.id.slice(0, 8)} ({job.fileName}) and its
      results. The video is kept. This can't be undone.
    </ConfirmDialog>
  );
};

export default DeleteJobDialog;
