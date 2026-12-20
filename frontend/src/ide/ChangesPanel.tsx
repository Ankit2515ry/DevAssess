import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { ErrorBox } from '../components/ErrorBox';
import { fetchChanges, fetchStarterFile, type FileChange } from '../session/api';
import type { FileApi } from './files';
import { TextDiff } from './TextDiff';

const NAMES = { NEW: 'new', MODIFIED: 'changed', DELETED: 'deleted' };

interface Props {
  sessionId: string;
  api: FileApi;
  /** Stores the open files first, so that the list is complete. */
  saveAll: () => Promise<void>;
}

/** What you changed, compared with the starter files. */
export default function ChangesPanel({ sessionId, api, saveAll }: Props) {
  const [chosen, setChosen] = useState<string | null>(null);
  const changes = useQuery({
    queryKey: ['changes', sessionId],
    queryFn: async ({ signal }) => {
      await saveAll();
      return fetchChanges(sessionId, signal);
    },
    staleTime: 0,
  });
  const file = changes.data?.find((change) => change.path === chosen) ?? changes.data?.[0];
  const texts = useQuery({
    queryKey: ['changes', sessionId, file?.path, file?.change, changes.dataUpdatedAt],
    queryFn: () => bothTexts(sessionId, api, file!),
    enabled: file !== undefined,
    gcTime: 0,
  });

  if (!changes.data) {
    return changes.isError ? (
      <div className="tests">
        <ErrorBox
          title="The changes could not be loaded"
          error={changes.error}
          busy={changes.isFetching}
          onRetry={() => changes.refetch()}
        />
      </div>
    ) : (
      <p className="hint">Comparing…</p>
    );
  }
  return (
    <div className="changes">
      <div className="change-list">
        <button type="button" disabled={changes.isFetching} onClick={() => changes.refetch()}>
          {changes.isFetching ? 'Comparing…' : 'Compare again'}
        </button>
        {changes.data.length === 0 && <p className="hint">You have not changed any file yet.</p>}
        <ul aria-label="Changed files">
          {changes.data.map((change) => (
            <li key={change.path}>
              <button
                type="button"
                className={change === file ? 'selected' : undefined}
                aria-pressed={change === file}
                onClick={() => setChosen(change.path)}
              >
                <span className="name">{change.path}</span>
                <span className={`badge ${change.change.toLowerCase()}`}>{NAMES[change.change]}</span>
              </button>
            </li>
          ))}
        </ul>
      </div>
      <div className="change-text">
        {texts.isError && (
          <p role="alert" className="hint">
            {texts.error.message}
          </p>
        )}
        {file && texts.data && (
          <TextDiff key={`${file.path} ${texts.dataUpdatedAt}`} path={file.path} {...texts.data} />
        )}
      </div>
    </div>
  );
}

async function bothTexts(sessionId: string, api: FileApi, file: FileChange) {
  const [original, now] = await Promise.all([
    file.change === 'NEW' ? '' : fetchStarterFile(sessionId, file.path),
    file.change === 'DELETED' ? '' : api.read(file.path).then((loaded) => loaded.text),
  ]);
  return { original, modified: now ?? '(This file is not text.)' };
}
