import { render, screen, waitFor } from '@testing-library/react';
import { afterEach, expect, it, vi } from 'vitest';
import LiveView from './LiveView';
import { calledUrls, mockFetch } from '../test/fetchMock';

afterEach(() => vi.unstubAllGlobals());

it('shows the rows as they arrive and only asks for new ones', async () => {
  const first = '0.0,10,20,TOP,0,0\n';
  const fetchFn = mockFetch({
    'GET /api/process/job1/rows': (url) => (url.endsWith('from=0') ? first : ''),
  });
  render(<LiveView jobId="job1" src="/api/video/a.mp4" />);
  expect(screen.getByText('Waiting for the first frames…')).toBeInTheDocument();
  expect(await screen.findByText('t 0.0s · x 10 · y 20 · hits 0 · shots 0')).toBeInTheDocument();
  await waitFor(() => expect(calledUrls(fetchFn)).toContain(`GET /api/process/job1/rows?from=${first.length}`), { timeout: 2000 });
});
