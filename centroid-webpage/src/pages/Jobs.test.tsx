import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';
import Jobs from './Jobs';
import { calledUrls, mockFetch } from '../test/fetchMock';
import { mockJobs } from '../mock/jobs';

afterEach(() => vi.unstubAllGlobals());

const renderPage = () =>
  render(
    <MemoryRouter>
      <Jobs />
    </MemoryRouter>,
  );

describe('Jobs page', () => {
  it('lists every job with a link to its results', async () => {
    mockFetch({ 'GET /api/jobs': () => mockJobs });
    renderPage();

    expect(await screen.findByRole('link', { name: 'View job 2348f737' })).toHaveAttribute('href', `/jobs/${mockJobs[0].id}`);
    expect(screen.getAllByRole('row')).toHaveLength(1 + mockJobs.length); // header + jobs
  });

  it('filters by status', async () => {
    mockFetch({ 'GET /api/jobs': () => mockJobs });
    renderPage();
    await screen.findByRole('table');

    await userEvent.click(screen.getByRole('button', { name: 'Error' }));
    expect(screen.getByRole('button', { name: 'Error' })).toHaveAttribute('aria-pressed', 'true');
    expect(screen.getAllByRole('row')).toHaveLength(2);
    expect(screen.getByText('FFA200')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Processing' }));
    expect(screen.getByText('No jobs with this status.')).toBeInTheDocument();
  });

  it('asks before deleting a job, then removes it', async () => {
    let jobs = mockJobs;
    const fetchFn = mockFetch({
      'GET /api/jobs': () => jobs,
      [`DELETE /api/jobs/${mockJobs[0].id}`]: () => {
        jobs = jobs.slice(1);
        return new Response(null, { status: 204 });
      },
    });
    renderPage();
    const deleteUrl = `DELETE /api/jobs/${mockJobs[0].id}`;

    // cancelling deletes nothing
    await userEvent.click(await screen.findByRole('button', { name: 'Delete job 2348f737' }));
    expect(screen.getByRole('dialog', { name: 'Are you sure?' })).toHaveTextContent('job 2348f737 (ensantina.mp4)');
    await userEvent.click(screen.getByRole('button', { name: 'Cancel' }));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(calledUrls(fetchFn)).not.toContain(deleteUrl);

    await userEvent.click(screen.getByRole('button', { name: 'Delete job 2348f737' }));
    await userEvent.click(screen.getByRole('button', { name: 'Delete job' }));
    await waitFor(() => expect(screen.queryByRole('link', { name: 'View job 2348f737' })).not.toBeInTheDocument());
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(calledUrls(fetchFn)).toContain(deleteUrl);
    expect(screen.getAllByRole('row')).toHaveLength(mockJobs.length);
  });

  it("keeps the pop-up open with the error if the job can't be deleted", async () => {
    mockFetch({
      'GET /api/jobs': () => mockJobs,
      [`DELETE /api/jobs/${mockJobs[0].id}`]: () => new Response(JSON.stringify({ error: 'In use' }), { status: 500 }),
    });
    renderPage();
    await userEvent.click(await screen.findByRole('button', { name: 'Delete job 2348f737' }));
    await userEvent.click(screen.getByRole('button', { name: 'Delete job' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('In use');
    expect(screen.getByRole('button', { name: 'Delete job' })).toBeEnabled();
  });

  it('explains what to do when there are no jobs', async () => {
    mockFetch({ 'GET /api/jobs': () => [] });
    renderPage();
    expect(await screen.findByText(/No jobs yet/)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Pick a video' })).toHaveAttribute('href', '/videos');
  });
});
