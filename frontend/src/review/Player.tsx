import { lazy, Suspense, useEffect, useMemo, useState } from 'react';
import type { ReplayEvent } from './api';
import { describeEvent, duration, Replay } from './replay';

const ReplayText = lazy(() => import('./ReplayText'));
const STEP_MS = 100;

interface Props {
  events: ReplayEvent[];
  /** When something was submitted. */
  submissions: string[];
  /** Go to this moment. */
  jump: { at: number } | null;
}

/** Shows the code at any moment. Playing goes from change to change, so pauses take no time. */
export function Player({ events, submissions, jump }: Props) {
  const replay = useMemo(() => new Replay(events), [events]);
  const start = Date.parse(events[0]!.at);
  const end = Date.parse(events.at(-1)!.at);
  const [count, setCount] = useState(() => replay.countAt(start));
  const [time, setTime] = useState(start);
  const [playing, setPlaying] = useState(false);
  const [chosen, setChosen] = useState<string | null>(null); // null: follow the work

  function goTo(moment: number) {
    setPlaying(false);
    setTime(moment);
    setCount(replay.countAt(moment));
  }
  function step(to: number) {
    const next = Math.max(1, Math.min(to, events.length));
    setCount(next);
    setTime(Date.parse(events[next - 1]!.at));
  }
  useEffect(() => {
    if (jump) {
      goTo(Math.max(start, Math.min(jump.at, end)));
      setChosen(null);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [jump]);
  useEffect(() => {
    if (!playing) {
      return;
    }
    if (count >= events.length) {
      setPlaying(false);
      return;
    }
    const timer = setTimeout(() => step(count + 1), STEP_MS);
    return () => clearTimeout(timer);
  });

  const files = useMemo(() => replay.at(count), [replay, count]);
  const last = replay.fileAt(count);
  const path = chosen !== null && files.has(chosen) ? chosen : last !== null && files.has(last) ? last : ([...files.keys()].at(-1) ?? null);
  const list = useMemo(() => {
    const entries = events.flatMap((event) => {
      const text = describeEvent(event);
      return text === null ? [] : [{ at: Date.parse(event.at), text }];
    });
    submissions.forEach((at) => entries.push({ at: Date.parse(at), text: 'Submitted' }));
    return entries.sort((a, b) => a.at - b.at);
  }, [events, submissions]);

  return (
    <div className="player">
      <div className="toolbar">
        <button
          type="button"
          className="primary"
          onClick={() => {
            if (!playing && count >= events.length) {
              step(1);
            }
            setPlaying(!playing);
          }}
        >
          {playing ? 'Pause' : 'Play'}
        </button>
        <button type="button" aria-label="One change back" disabled={count <= 1} onClick={() => (setPlaying(false), step(count - 1))}>
          ◀
        </button>
        <button
          type="button"
          aria-label="One change forward"
          disabled={count >= events.length}
          onClick={() => (setPlaying(false), step(count + 1))}
        >
          ▶
        </button>
        <input
          type="range"
          aria-label="Moment in the session"
          min={start}
          max={Math.max(end, start + 1)}
          value={time}
          aria-valuetext={new Date(time).toLocaleTimeString()}
          onChange={(e) => goTo(Number(e.target.value))}
        />
        <output>
          {new Date(time).toLocaleTimeString()} <small>(after {duration((time - start) / 1000)})</small>
        </output>
      </div>
      <div className="player-body">
        <div className="player-text">
          <div className="tabs" role="tablist" aria-label="Files at this moment">
            {[...files.keys()].map((file) => (
              <span key={file} className={file === path ? 'tab selected' : 'tab'}>
                <button
                  type="button"
                  role="tab"
                  aria-selected={file === path}
                  title={file}
                  onClick={() => setChosen(chosen === file ? null : file)}
                >
                  {file.slice(file.lastIndexOf('/') + 1)}
                </button>
              </span>
            ))}
          </div>
          <div className="editor-body">
            {path === null && <p className="hint">No file was open at this moment.</p>}
            {path !== null && files.get(path) === null && <p className="hint">This file is too large to be recorded.</p>}
            {path !== null && typeof files.get(path) === 'string' && (
              <Suspense fallback={<p className="hint">Loading the editor…</p>}>
                <ReplayText key={path} path={path} text={files.get(path)!} change={replay.changeAt(count, path)} />
              </Suspense>
            )}
          </div>
        </div>
        <ol className="events" aria-label="What happened">
          {list.map((entry, index) => (
            <li key={index} className={entry.at <= time ? 'past' : undefined}>
              <button type="button" onClick={() => goTo(Math.max(start, Math.min(entry.at, end)))}>
                <small>{new Date(entry.at).toLocaleTimeString()}</small> {entry.text}
              </button>
            </li>
          ))}
        </ol>
      </div>
    </div>
  );
}
