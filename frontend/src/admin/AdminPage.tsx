import { useMutation, useQuery, useQueryClient, type UseQueryResult } from '@tanstack/react-query';
import type { ReactNode } from 'react';
import { ErrorBox } from '../components/ErrorBox';
import { AdminNav } from '../review/AdminNav';
import {
  fetchNodes,
  fetchPools,
  fetchQueue,
  fetchSandboxes,
  killSandbox,
  setWarmTarget,
  type Pool,
  type Sandbox,
} from './api';

const EVERY_MS = 3000;

/** The operations page: what runs where, and how long people wait (FR-27). */
export default function AdminPage() {
  const queryClient = useQueryClient();
  const options = { refetchInterval: EVERY_MS, staleTime: 0 };
  const nodes = useQuery({ queryKey: ['admin', 'nodes'], queryFn: ({ signal }) => fetchNodes(signal), ...options });
  const sandboxes = useQuery({
    queryKey: ['admin', 'sandboxes'],
    queryFn: ({ signal }) => fetchSandboxes(signal),
    ...options,
  });
  const pools = useQuery({ queryKey: ['admin', 'pools'], queryFn: ({ signal }) => fetchPools(signal), ...options });
  const queue = useQuery({ queryKey: ['admin', 'queue'], queryFn: ({ signal }) => fetchQueue(signal), ...options });
  const refresh = () => queryClient.invalidateQueries({ queryKey: ['admin'] });
  const kill = useMutation({ mutationFn: killSandbox, onSettled: refresh });
  const target = useMutation({
    mutationFn: (change: Pick<Pool, 'stackProfile' | 'target'>) => setWarmTarget(change.stackProfile, change.target),
    onSettled: refresh,
  });
  const error = kill.error ?? target.error;

  return (
    <div className="admin">
      <AdminNav />
      <h1>Operations</h1>
      {error && (
        <p role="alert" className="error">
          {error.message}
        </p>
      )}

      <Section title="Hosts" query={nodes} empty="No host has reported yet. Is sandbox-node-agent running?">
        {(list) => (
          <table>
            <thead>
              <tr>
                <th>Host</th>
                <th>State</th>
                <th>Reserved for sandboxes</th>
                <th>Last sign of life</th>
              </tr>
            </thead>
            <tbody>
              {list.map((node) => (
                <tr key={node.id}>
                  <td>{node.id}</td>
                  <td className={node.state === 'ACTIVE' ? 'good' : 'bad'}>{node.state}</td>
                  <td>
                    <meter
                      aria-label={`Memory of ${node.id}`}
                      max={node.capacityMb}
                      high={node.capacityMb * 0.85}
                      value={node.reservedMb}
                    />{' '}
                    {node.reservedMb} of {node.capacityMb} MB
                  </td>
                  <td>{time(node.lastHeartbeatAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </Section>

      <Section title="Sandboxes" query={sandboxes} empty="No sandbox is open.">
        {(list) => (
          <table>
            <thead>
              <tr>
                <th>Sandbox</th>
                <th>State</th>
                <th>Stack</th>
                <th>Host</th>
                <th>Last used</th>
                <th>Backup</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {list.map((sandbox) => (
                <tr key={sandbox.id}>
                  <td title={sandbox.id}>
                    {kind(sandbox)} …{sandbox.id.slice(-6)}
                  </td>
                  <td>
                    {sandbox.state}
                    {sandbox.failureReason && ` (${sandbox.failureReason})`}
                  </td>
                  <td>{sandbox.stackProfile}</td>
                  <td>{sandbox.nodeId ?? '–'}</td>
                  <td>{time(sandbox.lastActivityAt)}</td>
                  <td>{time(sandbox.savedAt)}</td>
                  <td>
                    <button
                      type="button"
                      disabled={kill.isPending || sandbox.state === 'DESTROYING'}
                      onClick={() => {
                        const question = sandbox.sessionId
                          ? 'End this sandbox? Its session ends too, and the person loses the work.'
                          : 'End this warm sandbox?';
                        if (window.confirm(question)) {
                          kill.mutate(sandbox.id);
                        }
                      }}
                    >
                      End
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </Section>

      <Section title="Warm sandboxes" query={pools} empty="A stack appears here after its first session.">
        {(list) => (
          <>
            <p>
              Prepared containers that wait for the next session. Each one occupies memory. They are removed when a person
              needs the memory.
            </p>
            <table>
              <thead>
                <tr>
                  <th>Stack</th>
                  <th>Wanted</th>
                  <th>Ready</th>
                  <th>Memory each</th>
                </tr>
              </thead>
              <tbody>
                {list.map((pool) => (
                  <tr key={pool.stackProfile}>
                    <td>{pool.stackProfile}</td>
                    <td>
                      <button
                        type="button"
                        aria-label={`Fewer ${pool.stackProfile}`}
                        disabled={pool.target === 0 || target.isPending}
                        onClick={() => target.mutate({ ...pool, target: pool.target - 1 })}
                      >
                        −
                      </button>{' '}
                      {pool.target}{' '}
                      <button
                        type="button"
                        aria-label={`More ${pool.stackProfile}`}
                        disabled={pool.target === 20 || target.isPending}
                        onClick={() => target.mutate({ ...pool, target: pool.target + 1 })}
                      >
                        +
                      </button>
                    </td>
                    <td>
                      {pool.ready}
                      {pool.starting > 0 && ` (+${pool.starting} starting)`}
                    </td>
                    <td>{pool.reservedMb} MB</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </>
        )}
      </Section>

      <Section title="Grading" query={queue}>
        {(now) => (
          <dl className="numbers">
            <Fact name="Packing files" value={now.snapshotting} />
            <Fact name="Waiting" value={now.queued} />
            <Fact name="Running" value={now.running} />
            <Fact name="Oldest waits for" value={now.oldestSeconds === null ? '–' : `${now.oldestSeconds} s`} />
            <Fact name="Graded in the last hour" value={now.gradedLastHour} />
            <Fact name="Failed in the last day" value={now.failedLastDay} />
          </dl>
        )}
      </Section>
    </div>
  );
}

function Section<T>({
  title,
  query,
  empty,
  children,
}: {
  title: string;
  query: UseQueryResult<T, Error>;
  empty?: string;
  children: (data: T) => ReactNode;
}) {
  return (
    <section aria-label={title}>
      <h2>{title}</h2>
      {query.isPending && <p role="status">Loading…</p>}
      {query.isError && (
        <ErrorBox title="Not available" error={query.error} busy={query.isFetching} onRetry={() => query.refetch()} />
      )}
      {query.data !== undefined &&
        (Array.isArray(query.data) && query.data.length === 0 ? <p>{empty}</p> : children(query.data))}
    </section>
  );
}

function Fact({ name, value }: { name: string; value: ReactNode }) {
  return (
    <div>
      <dt>{name}</dt>
      <dd>{value}</dd>
    </div>
  );
}

const kind = (sandbox: Sandbox) => (!sandbox.sessionId ? 'Warm' : sandbox.practice ? 'Practice' : 'Timed');
const time = (iso: string | null) => (iso ? new Date(iso).toLocaleTimeString() : '–');
