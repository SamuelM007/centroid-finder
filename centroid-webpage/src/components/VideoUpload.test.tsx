import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';
import VideoUpload from './VideoUpload';
import { api } from '../api';

const video = new File(['video'], 'my shot.mp4', { type: 'video/mp4' });

function setup() {
  const onUploaded = vi.fn();
  render(
    <MemoryRouter>
      <VideoUpload onUploaded={onUploaded} />
    </MemoryRouter>,
  );
  return onUploaded;
}

// applyAccept: false, because "All files" in the file picker lets any file through
const pick = (file: File) => userEvent.setup({ applyAccept: false }).upload(screen.getByLabelText('Video file'), file);

afterEach(() => vi.restoreAllMocks());

describe('VideoUpload', () => {
  it('shows the progress, then links to the uploaded video', async () => {
    let finish: (name: string) => void = () => {};
    vi.spyOn(api, 'uploadVideo').mockImplementation((_file, onProgress) => {
      onProgress(40);
      return new Promise((resolve) => (finish = resolve));
    });
    const onUploaded = setup();
    await pick(video);

    expect(screen.getByRole('progressbar')).toHaveAttribute('aria-valuenow', '40');
    expect(screen.getByRole('button', { name: 'Upload video' })).toBeDisabled();
    expect(onUploaded).not.toHaveBeenCalled();

    finish('my shot.mp4');
    expect(await screen.findByRole('link', { name: 'Choose its color' })).toHaveAttribute('href', '/preview/my%20shot.mp4');
    expect(onUploaded).toHaveBeenCalledOnce();
  });

  it("shows the server's message when the upload fails", async () => {
    vi.spyOn(api, 'uploadVideo').mockRejectedValue(new Error('There is already a video named my shot.mp4.'));
    const onUploaded = setup();
    await pick(video);
    expect(await screen.findByRole('alert')).toHaveTextContent('already a video named my shot.mp4');
    expect(onUploaded).not.toHaveBeenCalled();
  });

  it("doesn't send files that aren't videos or are too big", async () => {
    const uploadVideo = vi.spyOn(api, 'uploadVideo');
    setup();
    await pick(new File(['text'], 'notes.txt'));
    expect(screen.getByRole('alert')).toHaveTextContent("notes.txt isn't a supported video");

    const huge = new File(['video'], 'huge.mp4');
    Object.defineProperty(huge, 'size', { value: 3 * 1024 ** 3 });
    await pick(huge);
    expect(screen.getByRole('alert')).toHaveTextContent('The limit is 2 GB');
    expect(uploadVideo).not.toHaveBeenCalled();
  });

  it('can be canceled', async () => {
    vi.spyOn(api, 'uploadVideo').mockImplementation(
      (_file, _onProgress, signal) =>
        new Promise((_resolve, reject) => signal.addEventListener('abort', () => reject(new Error('Upload canceled')))),
    );
    setup();
    await pick(video);
    await userEvent.click(screen.getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(screen.queryByRole('progressbar')).not.toBeInTheDocument());
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Upload video' })).toBeEnabled();
  });
});
