import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';
import { ApiError } from '../api/http';
import { ErrorBox } from '../components/ErrorBox';
import { ask, fetchConversation, type ChatMessage, type Conversation } from './api';
import { Messages } from './Messages';

const MAX_LENGTH = 2000;

const INTRODUCTIONS: Record<Conversation['policy'], string> = {
  OFF: 'This challenge has no tutor.',
  CONCEPTS: 'The tutor explains concepts. In this challenge it does not see your code and does not talk about the task.',
  HINTS: 'The tutor reads your files and gives hints, but no solutions.',
  FULL: 'The tutor reads your files and may help with everything.',
};

interface Props {
  sessionId: string;
  /** Stores the open files, so that the tutor reads what you see. */
  saveAll: () => Promise<void>;
}

export function TutorPanel({ sessionId, saveAll }: Props) {
  const queryClient = useQueryClient();
  const key = ['tutor', sessionId];
  const conversation = useQuery({
    queryKey: key,
    queryFn: ({ signal }) => fetchConversation(sessionId, signal),
    staleTime: Infinity,
  });
  const [text, setText] = useState('');
  /** What happens now. Afterwards it is a part of the conversation. */
  const [running, setRunning] = useState<Pick<ChatMessage, 'role' | 'content'>[] | null>(null);
  const [problem, setProblem] = useState<string | null>(null);
  const abort = useRef<AbortController | null>(null);
  const end = useRef<HTMLDivElement>(null);
  const follow = useRef(true); // not while the person reads something further up

  useEffect(() => () => abort.current?.abort(), []);
  useEffect(() => {
    if (follow.current) {
      end.current?.scrollIntoView?.({ block: 'end' });
    }
  }, [running, conversation.data]);

  async function send() {
    const question = text.trim();
    const controller = new AbortController();
    abort.current = controller;
    const reads: string[] = [];
    let answer = '';
    const show = () =>
      setRunning([
        { role: 'USER', content: question },
        ...reads.map((content) => ({ role: 'TOOL' as const, content })),
        ...(answer ? [{ role: 'ASSISTANT' as const, content: answer }] : []),
      ]);
    setText('');
    setProblem(null);
    follow.current = true;
    show();
    let ended = false;
    try {
      await saveAll().catch(() => {}); // then the tutor reads the last saved version
      for await (const event of ask(sessionId, question, controller.signal)) {
        if (event.type === 'text') {
          answer += event.text;
        } else if (event.type === 'reading') {
          reads.push(event.path);
        } else {
          ended = true;
          if (event.failed) {
            setProblem(
              answer
                ? 'The answer is not complete.'
                : 'The tutor did not answer. Perhaps its model is not running. This question does not count.',
            );
          }
        }
        show();
      }
      if (!ended) {
        setProblem('The connection was lost.');
      }
    } catch (error) {
      if (!controller.signal.aborted) {
        setProblem(error instanceof ApiError ? error.message : 'The connection was lost.');
        if (!answer) {
          setText(question); // nobody wants to type it again
        }
      }
    }
    await queryClient.invalidateQueries({ queryKey: key });
    setRunning(null);
  }

  const { data } = conversation;
  if (!data) {
    return (
      <section className="tutor" aria-label="Tutor">
        {conversation.isError ? (
          <ErrorBox
            title="The tutor is not available"
            error={conversation.error}
            busy={conversation.isFetching}
            onRetry={() => conversation.refetch()}
          />
        ) : (
          <p className="hint">Loading…</p>
        )}
      </section>
    );
  }
  const waiting = running !== null && running.at(-1)?.role !== 'ASSISTANT';
  return (
    <section className="tutor" aria-label="Tutor">
      <div
        className="chat-body"
        onScroll={({ currentTarget: c }) => (follow.current = c.scrollHeight - c.scrollTop - c.clientHeight < 40)}
      >
        <p className="facts">
          {INTRODUCTIONS[data.policy]} It is an AI and makes mistakes. The chat is saved, and reviewers can read it.
        </p>
        <Messages messages={[...data.messages, ...(running ?? [])]} />
        <p role="status" className="hint">
          {waiting && 'The tutor is thinking… The first answer takes longer.'}
        </p>
        {problem && <p role="alert">{problem}</p>}
        <div ref={end} />
      </div>
      <form
        onSubmit={(event) => {
          event.preventDefault();
          void send();
        }}
      >
        <textarea
          aria-label="Your question"
          placeholder={data.left > 0 ? 'Ask something. Enter sends it, Shift+Enter starts a new line.' : 'No questions left in this session.'}
          rows={3}
          maxLength={MAX_LENGTH}
          value={text}
          disabled={data.left === 0}
          onChange={(event) => setText(event.target.value)}
          onKeyDown={(event) => {
            if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
              event.preventDefault();
              event.currentTarget.form!.requestSubmit();
            }
          }}
        />
        <div className="toolbar">
          <small>{data.left} questions left</small>
          {running ? (
            <button type="button" onClick={() => abort.current?.abort()}>
              Stop
            </button>
          ) : (
            <button type="submit" className="primary" disabled={!text.trim() || data.left === 0}>
              Ask
            </button>
          )}
        </div>
      </form>
    </section>
  );
}
