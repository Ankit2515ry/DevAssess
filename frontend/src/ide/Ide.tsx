import { useQuery, useQueryClient } from '@tanstack/react-query';
import {
  lazy,
  Suspense,
  useCallback,
  useEffect,
  useMemo,
  useRef,
  useState,
  useSyncExternalStore,
  type ReactNode,
} from 'react';
import { Link } from 'react-router';
import { Group, Panel, Separator, useDefaultLayout } from 'react-resizable-panels';
import { ApiError } from '../api/http';
import { USER_KEY } from '../api/queryClient';
import { fetchChallenge, fetchTicket } from '../catalog/api';
import { ErrorBox } from '../components/ErrorBox';
import { Markdown } from '../components/Markdown';
import type { Submission } from '../results/api';
import { Results } from '../results/Results';
import { createStreamTicket, fetchWorkspace, type Session, type Workspace } from '../session/api';
import { TutorPanel } from '../tutor/TutorPanel';
import { Documents } from './documents';
import { fileApi, matches, type FileApi } from './files';
import { FileTree } from './FileTree';
import { PreviewPanel } from './PreviewPanel';
import { Recorder, sendTo } from './recorder';
import { StreamClient } from './stream';
import { TestPanel } from './TestPanel';
import { useTests } from './tests';

const ChangesPanel = lazy(() => import('./ChangesPanel'));
const EditorPane = lazy(() => import('./EditorPane'));
const TerminalView = lazy(() => import('./TerminalView'));
const MAX_TERMINALS = 4;

interface Props {
  session: Session;
  workspace: Workspace;
  /** The workspace is not usable for a moment, but it comes back, and this page stays. */
  moving: boolean;
  onReset: () => void;
  ending: boolean;
  onEnd: () => void;
  submitting: boolean;
  /** @param saveAll stores the open files, or throws */
  onSubmit: (saveAll: () => Promise<void>, kind: Submission['kind']) => void;
  /** Shows the remaining time. It gets a function that stores the open files. */
  countdown?: (saveAll: () => Promise<void>) => ReactNode;
}

export function Ide({ session, workspace, moving, onReset, ending, onEnd, submitting, onSubmit, countdown }: Props) {
  const { id } = session;
  const queryClient = useQueryClient();
  const treeKey = useMemo(() => ['tree', id], [id]);
  const refreshTree = useCallback(
    () => queryClient.invalidateQueries({ queryKey: treeKey }),
    [queryClient, treeKey],
  );
  const api = useMemo(() => fileApi(id), [id]);
  const [recorder] = useState(() => {
    if (!session.recorded) {
      return undefined;
    }
    // Calculated once from the answer that brought the session: the difference between the clocks
    const receivedAt = queryClient.getQueryState(['session', id])?.dataUpdatedAt ?? Date.now();
    const difference = Date.parse(session.serverTime) - receivedAt;
    return new Recorder(sendTo(id), () => Date.now() + difference);
  });
  const [documents] = useState(() => new Documents(api, () => void refreshTree(), recorder));
  const [stream] = useState(
    () =>
      new StreamClient(
        () => createStreamTicket(id),
        (error) => {
          if (error instanceof ApiError && error.status === 401) {
            queryClient.setQueryData(USER_KEY, null);
          } else {
            void queryClient.invalidateQueries({ queryKey: ['session', id] });
            void queryClient.invalidateQueries({ queryKey: ['workspace', id] });
          }
        },
      ),
  );
  const sandbox = useRef(workspace.sandboxId); // where the open files were loaded from
  const [seenMove, setSeenMove] = useState<string | null>(null);
  const files = useSyncExternalStore(documents.subscribe, documents.getSnapshot);
  const status = useSyncExternalStore(stream.onStatus, () => stream.status);
  const [active, setActive] = useState<string | null>(null);
  const saveAll = useCallback(() => documents.flushAll(), [documents]);
  const tests = useTests(stream, id, saveAll);
  const [submitted, setSubmitted] = useState(0);
  const practice = session.mode === 'PRACTICE';

  /** @param kind MANUAL can be repeated, FINAL ends the session */
  function submit(kind: Submission['kind']) {
    if (kind === 'FINAL' && !window.confirm('Submit your work? This ends the session, and you cannot change anything after it.')) {
      return;
    }
    setSubmitted((n) => n + 1);
    onSubmit(async () => {
      await documents.flushAll();
      if (documents.hasUnsaved()) {
        throw new Error('A file is not saved yet. Look at the open files, then submit again.');
      }
    }, kind);
  }

  const tree = useQuery({ queryKey: treeKey, queryFn: ({ signal }) => api.tree(signal), staleTime: 0 });
  const challenge = useQuery({
    queryKey: ['challenge', session.challengeSlug],
    queryFn: ({ signal }) => fetchChallenge(session.challengeSlug, signal),
  });
  const version = challenge.data?.version;
  const ticket = useQuery({
    queryKey: ['ticket', session.challengeSlug, version],
    queryFn: ({ signal }) => fetchTicket(session.challengeSlug, version!, signal),
    enabled: version !== undefined,
  });
  const rules = challenge.data?.stacks.find((stack) => stack.profile === session.stackProfile);
  const isLocked = (path: string) =>
    rules !== undefined &&
    (!rules.editable.some((pattern) => matches(pattern, path)) || rules.deny.some((pattern) => matches(pattern, path)));

  useEffect(() => {
    const unsubscribe = stream.onMessage((message) => {
      if (message.type === 'files.changed') {
        void refreshTree();
        void documents.changedOnDisk(message.paths, message.hashes);
      } else if (message.type === 'ready') {
        // Messages may have been lost while we were not connected
        void Promise.all([fetchWorkspace(id), api.tree()]).then(
          ([now, found]) => {
            queryClient.setQueryData(['workspace', id], now);
            queryClient.setQueryData(treeKey, found);
            const moved = now.sandboxId !== sandbox.current;
            sandbox.current = now.sandboxId;
            return moved ? documents.saveAgain(found.entries) : documents.recheck(found.entries);
          },
          () => {},
        );
      }
    });
    stream.start();
    return () => {
      unsubscribe();
      stream.stop();
    };
  }, [stream, documents, api, queryClient, treeKey, refreshTree, id]);

  useEffect(() => {
    const saveNow = () => void documents.flushAll();
    const warn = (event: BeforeUnloadEvent) => {
      if (documents.hasUnsaved()) {
        saveNow();
        event.preventDefault(); // the browser asks whether to leave
      }
    };
    document.addEventListener('visibilitychange', saveNow);
    window.addEventListener('beforeunload', warn);
    return () => {
      saveNow();
      document.removeEventListener('visibilitychange', saveNow);
      window.removeEventListener('beforeunload', warn);
    };
  }, [documents]);

  useEffect(() => {
    if (!recorder) {
      return;
    }
    const seen = () => {
      recorder.visible(document.visibilityState === 'visible');
      void recorder.flush(document.visibilityState === 'hidden'); // perhaps the page is being closed
    };
    recorder.start();
    document.addEventListener('visibilitychange', seen);
    return () => {
      document.removeEventListener('visibilitychange', seen);
      recorder.stop();
    };
  }, [recorder]);

  // A file can disappear, for example when it is deleted in the terminal
  const shown = files.some((file) => file.path === active) ? active : (files.at(-1)?.path ?? null);

  function open(path: string) {
    setActive(path);
    void documents.open(path);
  }

  const hasTutor = session.aiPolicy !== 'OFF';
  const [tutorOpen, setTutorOpen] = useState(() => hasTutor && localStorage.getItem('tutor-open') === 'true');
  function toggleTutor() {
    localStorage.setItem('tutor-open', String(!tutorOpen));
    setTutorOpen(!tutorOpen);
  }
  const columns = useDefaultLayout({
    id: 'ide-columns',
    panelIds: ['ticket', 'files', 'editor', ...(tutorOpen ? ['tutor'] : [])], // each combination has its own sizes
    storage: localStorage,
  });
  const rows = useDefaultLayout({ id: 'ide-rows', storage: localStorage });

  return (
    <div className="ide">
      <div className="hud">
        <h1>{challenge.data?.title ?? session.challengeSlug}</h1>
        <span role="status" className="saved">
          {saveState(files)}
          {workspace.savedAt && <small title="Every 30 seconds, your work is also copied to a safe place"> · backup {time(workspace.savedAt)}</small>}
        </span>
        {(status === 'connecting' || status === 'reconnecting') && (
          <span role="status" className="offline">
            {status === 'connecting' ? 'Connecting…' : 'Reconnecting…'}
          </span>
        )}
        {session.recorded && (
          <span className="recorded" title="Your work in the editor and in the terminals is recorded for a review, as the rules say.">
            Recorded
          </span>
        )}
        {countdown?.(saveAll)}
        {hasTutor && (
          <button type="button" aria-pressed={tutorOpen} onClick={toggleTutor}>
            Tutor
          </button>
        )}
        {session.contestSlug && <Link to={`/contests/${session.contestSlug}`}>Contest</Link>}
        {session.mode !== 'TIMED' && (
          <button type="button" className="primary" disabled={submitting || ending} onClick={() => submit('MANUAL')}>
            {submitting ? 'Submitting…' : 'Submit'}
          </button>
        )}
        {!practice && (
          <button type="button" className="primary" disabled={submitting || ending} onClick={() => submit('FINAL')}>
            {submitting && session.mode === 'TIMED' ? 'Submitting…' : 'Submit and finish'}
          </button>
        )}
        <button
          type="button"
          disabled={ending || submitting || moving}
          onClick={() => {
            if (window.confirm('Go back to the starter files? ALL your changes in this session will be deleted.')) {
              onReset();
            }
          }}
        >
          Start over
        </button>
        {practice && ( // the others end with their final submission
          <button
            type="button"
            disabled={ending || submitting}
            onClick={() => {
              if (window.confirm('End this session? The workspace and all your changes will be deleted. Your results stay.')) {
                onEnd();
              }
            }}
          >
            {ending ? 'Ending…' : 'End session'}
          </button>
        )}
      </div>
      {workspace.movedAt && workspace.movedAt !== seenMove && !moving && (
        <p role="status" className="conflict">
          <span>
            Your workspace moved to another computer, because the old one failed.{' '}
            {workspace.movedSavedAt
              ? `Files that were not open here are from ${time(workspace.movedSavedAt)}.`
              : 'Files that were not open here are the starter files.'}
            {!practice && ' You got the lost time back.'} Programs in the terminals have to be started again.
          </span>
          <button type="button" onClick={() => setSeenMove(workspace.movedAt)}>
            OK
          </button>
        </p>
      )}
      {moving && (
        <Cover>
          <h2>Moving your workspace</h2>
          <p>
            The computer that ran it has a problem. Your work is saved and comes back in a moment.
            {!practice && ' The clock stands still.'}
          </p>
        </Cover>
      )}
      {!moving && status === 'taken' && (
        <Cover>
          <h2>This session is open in another tab</h2>
          <p>Only one tab at a time can work on it.</p>
          <button type="button" className="primary" onClick={() => stream.takeBack()}>
            Use this tab
          </button>
        </Cover>
      )}
      <Group orientation="vertical" className="panels" {...rows}>
        <Panel id="top" defaultSize="65%" minSize="20%">
          <Group orientation="horizontal" {...columns}>
            <Panel id="ticket" defaultSize="25%" minSize="12%" className="pane">
              {ticket.data ? <Markdown text={ticket.data} /> : <p>{ticket.isError ? 'The ticket is not available.' : 'Loading…'}</p>}
            </Panel>
            <Separator className="separator" />
            <Panel id="files" defaultSize="20%" minSize="10%" className="pane">
              {tree.isError && !tree.data && (
                <ErrorBox title="No files" error={tree.error} busy={tree.isFetching} onRetry={() => tree.refetch()} />
              )}
              <FileTree
                entries={tree.data?.entries ?? []}
                selected={shown}
                isLocked={isLocked}
                onOpen={open}
                onCreate={async (path) => {
                  await api.write(path, '', null);
                  await refreshTree();
                  open(path);
                }}
                onRename={async (from, to) => {
                  if (!(await documents.close(from))) {
                    throw new Error('Save the file first.');
                  }
                  try {
                    await api.move(from, to);
                  } catch (error) {
                    open(from);
                    throw error;
                  }
                  await refreshTree();
                  open(to);
                }}
                onDelete={async (path) => {
                  await documents.flush(path);
                  await api.remove(path, documents.versionOf(path));
                  await documents.close(path, true);
                  await refreshTree();
                }}
              />
            </Panel>
            <Separator className="separator" />
            <Panel id="editor" minSize="20%">
              <Suspense fallback={<p className="hint">Loading the editor…</p>}>
                <EditorPane
                  documents={documents}
                  files={files}
                  active={shown}
                  onSelect={setActive}
                  onClose={(path) => void documents.close(path)}
                />
              </Suspense>
            </Panel>
            {tutorOpen && (
              <>
                <Separator className="separator" />
                <Panel id="tutor" defaultSize="25%" minSize="15%">
                  <TutorPanel sessionId={id} saveAll={saveAll} />
                </Panel>
              </>
            )}
          </Group>
        </Panel>
        <Separator className="separator" />
        <Panel id="bottom" defaultSize="35%" minSize="10%">
          <BottomPanel
            stream={stream}
            session={session}
            sandboxId={workspace.sandboxId}
            api={api}
            saveAll={saveAll}
            tests={tests}
            submitted={submitted}
          />
        </Panel>
      </Group>
    </div>
  );
}

/** Covers the editor while it cannot be used. */
function Cover({ children }: { children: ReactNode }) {
  return (
    <div className="cover">
      <div role="alert">{children}</div>
    </div>
  );
}

const time = (iso: string) => new Date(iso).toLocaleTimeString();

function BottomPanel({
  stream,
  session,
  sandboxId,
  api,
  saveAll,
  tests,
  submitted,
}: {
  stream: StreamClient;
  session: Session;
  sandboxId: string;
  api: FileApi;
  saveAll: () => Promise<void>;
  tests: ReturnType<typeof useTests>;
  /** Changes with every click on "Submit": then the results are shown. */
  submitted: number;
}) {
  const sessionId = session.id;
  const key = `terminals-${sessionId}`;
  const [terminals, setTerminals] = useState<number[]>(() => readTerminals(key));
  const [shown, setShown] = useState<number | 'tests' | 'results' | 'preview' | 'changes'>(terminals[0] ?? 'tests');
  useEffect(() => {
    if (submitted > 0) {
      setShown('results');
    }
  }, [submitted]);

  function change(next: number[]) {
    setTerminals(next);
    localStorage.setItem(key, JSON.stringify(next)); // after a reload, the same terminals open again
  }
  function add() {
    const free = [1, 2, 3, 4].find((number) => !terminals.includes(number))!;
    change([...terminals, free].sort());
    setShown(free);
  }
  function close(number: number) {
    stream.send({ type: 'term.close', termId: number });
    const left = terminals.filter((n) => n !== number);
    change(left);
    if (shown === number) {
      setShown(left[0] ?? 'tests');
    }
  }

  return (
    <section className="bottom" aria-label="Terminals and tests">
      <div className="tabs" role="tablist" aria-label="Terminals and tests">
        <span className={shown === 'tests' ? 'tab selected' : 'tab'}>
          <button type="button" role="tab" aria-selected={shown === 'tests'} onClick={() => setShown('tests')}>
            Tests
          </button>
        </span>
        <span className={shown === 'results' ? 'tab selected' : 'tab'}>
          <button type="button" role="tab" aria-selected={shown === 'results'} onClick={() => setShown('results')}>
            Results
          </button>
        </span>
        <span className={shown === 'changes' ? 'tab selected' : 'tab'}>
          <button type="button" role="tab" aria-selected={shown === 'changes'} onClick={() => setShown('changes')}>
            Changes
          </button>
        </span>
        <span className={shown === 'preview' ? 'tab selected' : 'tab'}>
          <button type="button" role="tab" aria-selected={shown === 'preview'} onClick={() => setShown('preview')}>
            Preview
          </button>
        </span>
        {terminals.map((number) => (
          <span key={number} className={shown === number ? 'tab selected' : 'tab'}>
            <button type="button" role="tab" aria-selected={shown === number} onClick={() => setShown(number)}>
              Terminal {number}
            </button>
            <button type="button" aria-label={`Close terminal ${number}`} onClick={() => close(number)}>
              ×
            </button>
          </span>
        ))}
        {terminals.length < MAX_TERMINALS && (
          <button type="button" className="add" aria-label="New terminal" onClick={add}>
            +
          </button>
        )}
      </div>
      <div className="bottom-body">
        {shown === 'tests' && <TestPanel run={tests.run} onRun={() => void tests.start()} />}
        {shown === 'results' && (
          <div className="tests">
            <Results sessionId={sessionId} />
          </div>
        )}
        {shown === 'changes' && (
          <Suspense fallback={<p className="hint">Comparing…</p>}>
            <ChangesPanel sessionId={sessionId} api={api} saveAll={saveAll} />
          </Suspense>
        )}
        <PreviewPanel
          sessionId={sessionId}
          sandboxId={sandboxId}
          stackProfile={session.stackProfile}
          visible={shown === 'preview'}
        />
        <Suspense fallback={null}>
          {terminals.map((number) => (
            <TerminalView key={number} stream={stream} termId={number} visible={shown === number} />
          ))}
        </Suspense>
      </div>
    </section>
  );
}

function readTerminals(key: string): number[] {
  try {
    const saved: unknown = JSON.parse(localStorage.getItem(key) ?? '[1]');
    return Array.isArray(saved) ? saved.filter((n): n is number => [1, 2, 3, 4].includes(n as number)) : [1];
  } catch {
    return [1];
  }
}

function saveState(files: { dirty: boolean; saving: boolean; conflict: object | null }[]) {
  if (files.some((file) => file.conflict)) {
    return 'A file needs your decision';
  }
  if (files.some((file) => file.saving)) {
    return 'Saving…';
  }
  return files.some((file) => file.dirty) ? 'Not saved yet' : 'All changes saved';
}
