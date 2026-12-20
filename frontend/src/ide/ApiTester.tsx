import { useState, type FormEvent } from 'react';

const METHODS = ['GET', 'POST', 'PUT', 'PATCH', 'DELETE'];

interface Answer {
  status: string;
  ms: number;
  headers: string;
  body: string;
  error?: string;
}

/** Sends requests to the program in the sandbox, like a small Postman. */
export function ApiTester({ url }: { url: string }) {
  const [method, setMethod] = useState('GET');
  const [path, setPath] = useState('/');
  const [extra, setExtra] = useState('');
  const [body, setBody] = useState('');
  const [busy, setBusy] = useState(false);
  const [answer, setAnswer] = useState<Answer | null>(null);
  const hasBody = method !== 'GET' && method !== 'DELETE';

  async function send(event: FormEvent) {
    event.preventDefault();
    const headers = readHeaders(extra);
    if (!headers) {
      setAnswer({ status: '', ms: 0, headers: '', body: '', error: 'Write one header per line, like X-Customer: asha' });
      return;
    }
    if (hasBody && body && !headers.has('Content-Type')) {
      headers.set('Content-Type', 'application/json');
    }
    setBusy(true);
    const start = performance.now();
    try {
      const response = await fetch(new URL(path.replace(/^\/*/, '/'), url), {
        method,
        body: hasBody && body ? body : undefined,
        headers,
        credentials: 'omit',
      });
      const text = await response.text();
      setAnswer({
        status: `${response.status} ${response.statusText}`.trim(),
        ms: Math.round(performance.now() - start),
        headers: [...response.headers].map(([name, value]) => `${name}: ${value}`).join('\n'),
        body: pretty(text),
        error: response.headers.get('X-Preview-Error') ?? undefined,
      });
    } catch {
      setAnswer({ status: '', ms: 0, headers: '', body: '', error: 'The preview cannot be reached.' });
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="api-tester">
      <form onSubmit={send}>
        <div className="toolbar">
          <select aria-label="Method" value={method} onChange={(event) => setMethod(event.target.value)}>
            {METHODS.map((name) => (
              <option key={name}>{name}</option>
            ))}
          </select>
          <input
            aria-label="Path"
            placeholder="/api/books?limit=5"
            value={path}
            onChange={(event) => setPath(event.target.value)}
          />
          <button type="submit" className="primary" disabled={busy}>
            {busy ? 'Waiting…' : 'Send'}
          </button>
        </div>
        <textarea
          aria-label="Headers"
          className="headers"
          placeholder="Headers, one per line. For example X-Customer: asha"
          spellCheck={false}
          value={extra}
          onChange={(event) => setExtra(event.target.value)}
        />
        {hasBody && (
          <textarea
            aria-label="JSON body"
            placeholder='{"title": "…"}'
            spellCheck={false}
            value={body}
            onChange={(event) => setBody(event.target.value)}
          />
        )}
      </form>
      {answer?.error && <p role="alert">{answer.error}</p>}
      {answer && !answer.error && (
        <div role="status" aria-label="Answer">
          <p>
            <strong>{answer.status}</strong> <small>{answer.ms} ms</small>
          </p>
          <pre>{answer.body}</pre>
          <details>
            <summary>Headers</summary>
            <pre>{answer.headers}</pre>
          </details>
        </div>
      )}
    </div>
  );
}

function pretty(text: string) {
  try {
    return JSON.stringify(JSON.parse(text), null, 2);
  } catch {
    return text;
  }
}

/** null when a line is not a header. */
function readHeaders(text: string) {
  const headers = new Headers();
  try {
    for (const line of text.split('\n').filter((part) => part.trim())) {
      const colon = line.indexOf(':');
      headers.append(line.slice(0, Math.max(colon, 0)).trim(), line.slice(colon + 1).trim());
    }
    return headers;
  } catch {
    return null;
  }
}
