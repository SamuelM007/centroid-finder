import { useRef, useState, type ChangeEvent } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';

/** Video types the server accepts (see `InputValidator.java`). */
const VIDEO_EXTENSIONS = ['.mp4', '.mov', '.avi', '.mkv', '.webm'];

/** Largest upload the server accepts (see `application.properties`). */
const MAX_BYTES = 2 * 1024 ** 3;

type Upload =
  | { state: 'idle' }
  | { state: 'uploading'; fileName: string; percent: number }
  | { state: 'done'; fileName: string }
  | { state: 'error'; message: string };

/** Why this file can't be uploaded, or `null` if it can. Saves sending a big file just to have it refused. */
function problemWith(file: File): string | null {
  const name = file.name.toLowerCase();
  if (!VIDEO_EXTENSIONS.some((ext) => name.endsWith(ext))) {
    return `${file.name} isn't a supported video. Use ${VIDEO_EXTENSIONS.join(', ')}.`;
  }
  if (file.size > MAX_BYTES) return `${file.name} is too big. The limit is 2 GB.`;
  return null;
}

interface Props {
  /** Called after a video has been uploaded, so the page can show it. */
  onUploaded: () => void;
}

/**
 * "Upload video" button. Under it, a loading bar with a Cancel button while the file is
 * sent, then a link to the new video or the reason it failed.
 */
const VideoUpload = ({ onUploaded }: Props) => {
  const [upload, setUpload] = useState<Upload>({ state: 'idle' });
  const input = useRef<HTMLInputElement>(null);
  const controller = useRef<AbortController | null>(null);

  const handlePick = async (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    // so picking the same file again still counts as a change
    e.target.value = '';
    if (!file) return;

    const problem = problemWith(file);
    if (problem) {
      setUpload({ state: 'error', message: problem });
      return;
    }

    const abort = new AbortController();
    controller.current = abort;
    setUpload({ state: 'uploading', fileName: file.name, percent: 0 });
    try {
      const fileName = await api.uploadVideo(
        file,
        (percent) => setUpload({ state: 'uploading', fileName: file.name, percent }),
        abort.signal,
      );
      setUpload({ state: 'done', fileName });
      onUploaded();
    } catch (err: unknown) {
      if (abort.signal.aborted) setUpload({ state: 'idle' });
      else setUpload({ state: 'error', message: err instanceof Error ? err.message : 'Upload failed' });
    }
  };

  return (
    <>
      <input
        ref={input}
        type="file"
        hidden
        aria-label="Video file"
        accept={VIDEO_EXTENSIONS.join(',')}
        onChange={handlePick}
      />
      <button
        type="button"
        className="btn btn--primary"
        disabled={upload.state === 'uploading'}
        onClick={() => input.current?.click()}
      >
        Upload video
      </button>

      {upload.state === 'uploading' && (
        <div className="notice notice--row upload-status">
          <div className="stack stack--xs upload-status__progress">
            <div className="row-between small">
              <span className="upload-status__name">
                {/* once everything is sent, the server still has to check and save it */}
                {upload.percent < 100 ? 'Uploading' : 'Checking'} {upload.fileName}…
              </span>
              <span className="strong">{upload.percent}%</span>
            </div>
            <div
              className="progress"
              role="progressbar"
              aria-label="Uploading video"
              aria-valuemin={0}
              aria-valuemax={100}
              aria-valuenow={upload.percent}
            >
              <div className="progress__bar progress__bar--known" style={{ width: `${upload.percent}%` }} />
            </div>
          </div>
          {upload.percent < 100 && (
            <button type="button" className="btn btn--secondary" onClick={() => controller.current?.abort()}>
              Cancel
            </button>
          )}
        </div>
      )}
      {upload.state === 'done' && (
        <div className="notice notice--row upload-status" role="status">
          <span className="upload-status__name">Uploaded {upload.fileName}.</span>
          <Link to={`/preview/${encodeURIComponent(upload.fileName)}`}>Choose its color</Link>
        </div>
      )}
      {upload.state === 'error' && (
        <div className="notice notice--error upload-status upload-status__name" role="alert">
          {upload.message}
        </div>
      )}
    </>
  );
};

export default VideoUpload;
