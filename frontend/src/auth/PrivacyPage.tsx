import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { useNavigate } from 'react-router';
import { request } from '../api/http';
import { USER_KEY } from '../api/queryClient';
import { ErrorBox } from '../components/ErrorBox';

export function PrivacyPage() {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const [confirming, setConfirming] = useState(false);

  const exportData = useMutation({
    mutationFn: async () => {
      const response = await request('/api/v1/me/export');
      const blob = await response.blob();
      const url = URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = url;
      link.download = 'devassess-data.json';
      document.body.append(link);
      link.click();
      link.remove();
      URL.revokeObjectURL(url);
    },
  });

  const deleteAccount = useMutation({
    mutationFn: async () => {
      await request('/api/v1/me', { method: 'DELETE' });
    },
    onSuccess: () => {
      queryClient.removeQueries({ predicate: (query) => query.queryKey[0] !== USER_KEY[0] });
      queryClient.setQueryData(USER_KEY, null);
      void navigate('/');
    },
  });

  return (
    <section>
      <h1>Privacy and your data</h1>
      <p>
        DevAssess stores only what it needs to run coding assessments: your account profile from GitHub,
        your workspaces and submissions, notifications, AI tutor chats, and audit records.
      </p>
      <ul>
        <li>
          <strong>Practice sessions</strong> store only your saved files and submissions. Detailed
          recording (edits, commands, focus changes) runs only in timed sessions and contests, after
          you accept the rules.
        </li>
        <li>
          <strong>Retention:</strong> read notifications are deleted after 90 days; MongoDB activity
          recordings expire automatically via TTL; expired sign-in sessions are cleaned hourly.
        </li>
        <li>
          <strong>Deleting your account</strong> anonymizes your profile, removes your sign-in link
          and active tokens, deletes notifications and AI tutor chats, and keeps contest standings as{' '}
          <code>deleted user</code> so rankings remain consistent.
        </li>
      </ul>

      <h2>Download your data</h2>
      <p>Download a JSON copy of your account profile, linked providers, roles, and audit entries.</p>
      {exportData.isError && (
        <ErrorBox
          title="Could not export your data"
          error={exportData.error}
          busy={exportData.isPending}
          onRetry={() => exportData.mutate()}
        />
      )}
      <button type="button" disabled={exportData.isPending} onClick={() => exportData.mutate()}>
        {exportData.isPending ? 'Preparing…' : 'Download my data'}
      </button>

      <h2>Delete your account</h2>
      <p>This action cannot be undone. You will be signed out immediately.</p>
      {deleteAccount.isError && (
        <ErrorBox
          title="Could not delete your account"
          error={deleteAccount.error}
          busy={deleteAccount.isPending}
          onRetry={() => deleteAccount.mutate()}
        />
      )}
      {!confirming ? (
        <button type="button" onClick={() => setConfirming(true)}>
          Delete my account
        </button>
      ) : (
        <div className="toolbar">
          <button
            type="button"
            className="primary"
            disabled={deleteAccount.isPending}
            onClick={() => deleteAccount.mutate()}
          >
            {deleteAccount.isPending ? 'Deleting…' : 'Yes, delete permanently'}
          </button>
          <button type="button" disabled={deleteAccount.isPending} onClick={() => setConfirming(false)}>
            Cancel
          </button>
        </div>
      )}
    </section>
  );
}
