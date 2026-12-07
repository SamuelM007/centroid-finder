import { useEffect, useRef, type ReactNode } from 'react';

interface Props {
  /** The question, e.g. "Are you sure?". */
  title: string;
  /** What will happen if the user confirms. */
  children: ReactNode;
  /** Text of the confirm button. */
  confirmLabel: string;
  /** True while the action is running: both buttons are disabled. */
  busy?: boolean;
  /** Shown if the action failed. */
  error?: string | null;
  onConfirm: () => void;
  /** Called for the Cancel button and the Esc key. */
  onCancel: () => void;
}

/**
 * Pop-up that asks the user to confirm something that can't be undone. Render it to open it,
 * and stop rendering it to close it. The rest of the page can't be used while it's open, and
 * Cancel is focused first so pressing Enter by accident is safe.
 */
const ConfirmDialog = ({ title, children, confirmLabel, busy = false, error, onConfirm, onCancel }: Props) => {
  const ref = useRef<HTMLDialogElement>(null);

  useEffect(() => {
    const dialog = ref.current;
    dialog?.showModal();
    return () => dialog?.close();
  }, []);

  return (
    <dialog
      ref={ref}
      className="dialog card"
      aria-labelledby="dialog-title"
      onCancel={(e) => {
        e.preventDefault(); // the parent decides when it closes
        if (!busy) onCancel();
      }}
    >
      <div className="stack">
        <h2 id="dialog-title">{title}</h2>
        <div className="muted">{children}</div>
        {error && (
          <p className="hint hint--bad" role="alert">
            {error}
          </p>
        )}
        <div className="button-row dialog__buttons">
          <button type="button" className="btn btn--secondary" onClick={onCancel} disabled={busy}>
            Cancel
          </button>
          <button type="button" className="btn btn--danger" onClick={onConfirm} disabled={busy}>
            {confirmLabel}
          </button>
        </div>
      </div>
    </dialog>
  );
};

export default ConfirmDialog;
