import { useQuery } from '@tanstack/react-query';
import { useState, type FormEvent } from 'react';
import { createPreview } from '../session/api';
import { ApiTester } from './ApiTester';

/** How each kind of project is started, and on which port it then listens. */
const STARTS: Record<string, { port: number; command: string }> = {
  'java-spring-maven': { port: 8080, command: 'mvn -o spring-boot:run' },
  'python-django': { port: 8000, command: 'python manage.py migrate && python manage.py runserver' },
  'node-express': { port: 8080, command: 'npm start' },
};

export const startOf = (stackProfile: string) =>
  STARTS[stackProfile.split('@')[0]!] ?? { port: 8080, command: 'your program' };

interface Props {
  sessionId: string;
  /** A new sandbox needs a new address. */
  sandboxId: string;
  stackProfile: string;
  visible: boolean;
}

/**
 * The running program of the candidate. It has an address of its own, so for the browser it is
 * another website, and it cannot touch this page (design 06 §6).
 */
export function PreviewPanel({ sessionId, sandboxId, stackProfile, visible }: Props) {
  const start = startOf(stackProfile);
  const [port, setPort] = useState(start.port);
  const [typed, setTyped] = useState(String(start.port));
  const [view, setView] = useState<'page' | 'api'>('page');
  const [reload, setReload] = useState(0);
  const [opened, setOpened] = useState(false);
  if (visible && !opened) {
    setOpened(true); // nothing happens before somebody looks at it
  }
  const preview = useQuery({
    queryKey: ['preview', sandboxId, port],
    queryFn: () => createPreview(sessionId, port),
    enabled: opened,
    staleTime: Infinity,
  });
  const url = preview.data?.url;

  function changePort(event: FormEvent) {
    event.preventDefault();
    const number = Number(typed);
    if (number === port) {
      setReload((n) => n + 1);
    } else {
      setPort(number);
    }
  }

  return (
    <div className="preview" hidden={!visible}>
      <form className="toolbar" onSubmit={changePort}>
        <button type="button" aria-pressed={view === 'page'} onClick={() => setView('page')}>
          Page
        </button>
        <button type="button" aria-pressed={view === 'api'} onClick={() => setView('api')}>
          API tester
        </button>
        <label>
          Port{' '}
          <input
            type="number"
            min={1024}
            max={65535}
            required
            value={typed}
            onChange={(event) => setTyped(event.target.value)}
          />
        </label>
        <button type="submit">{Number(typed) === port ? 'Reload' : 'Show'}</button>
        {url && (
          <a href={url} target="_blank" rel="noreferrer">
            Open in a new tab
          </a>
        )}
        <span>
          Start your program in a terminal: <code>{start.command}</code>
        </span>
      </form>
      {preview.isError && (
        <p role="alert" className="hint">
          {preview.error.message}{' '}
          <button type="button" onClick={() => preview.refetch()}>
            Try again
          </button>
        </p>
      )}
      {url && (
        <>
          <iframe
            key={`${url} ${reload}`}
            title="Preview of your program"
            src={url}
            hidden={view !== 'page'}
            sandbox="allow-scripts allow-forms allow-same-origin allow-popups"
          />
          {view === 'api' && <ApiTester url={url} />}
        </>
      )}
    </div>
  );
}
