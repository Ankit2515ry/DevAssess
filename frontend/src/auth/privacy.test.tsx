import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router';
import { afterEach, expect, test, vi } from 'vitest';
import { PrivacyPage } from './PrivacyPage';

afterEach(() => {
  vi.restoreAllMocks();
});

test('shows privacy details and confirms before deleting account', async () => {
  const fetchMock = vi.fn().mockResolvedValue(new Response(null, { status: 204 }));
  vi.stubGlobal('fetch', fetchMock);
  const queryClient = new QueryClient();
  const user = userEvent.setup();

  render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <PrivacyPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );

  expect(screen.getByRole('heading', { name: 'Privacy and your data' })).toBeTruthy();
  expect(screen.getByRole('button', { name: 'Download my data' })).toBeTruthy();

  await user.click(screen.getByRole('button', { name: 'Delete my account' }));
  await user.click(screen.getByRole('button', { name: 'Cancel' }));
  expect(fetchMock).not.toHaveBeenCalled();

  await user.click(screen.getByRole('button', { name: 'Delete my account' }));
  await user.click(screen.getByRole('button', { name: 'Yes, delete permanently' }));

  expect(fetchMock).toHaveBeenCalledWith(
    '/api/v1/me',
    expect.objectContaining({ method: 'DELETE' }),
  );
});
