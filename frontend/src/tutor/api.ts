import { getJson, request } from '../api/http';

export interface ChatMessage {
  id: string;
  /** TOOL: the tutor read the file that content names. */
  role: 'USER' | 'ASSISTANT' | 'TOOL';
  content: string;
  createdAt: string;
}

export interface Conversation {
  policy: 'OFF' | 'CONCEPTS' | 'HINTS' | 'FULL';
  /** How many more questions are allowed. */
  left: number;
  messages: ChatMessage[];
}

export type TutorEvent =
  | { type: 'text'; text: string }
  | { type: 'reading'; path: string }
  | { type: 'done'; failed: boolean; left: number };

const path = (sessionId: string) => `/api/v1/sessions/${encodeURIComponent(sessionId)}/assistant/messages`;

export const fetchConversation = (sessionId: string, signal?: AbortSignal) =>
  getJson<Conversation>(path(sessionId), signal);

/** For administrators. Each look is written to the audit log. */
export const fetchChat = (sessionId: string, signal?: AbortSignal) =>
  getJson<ChatMessage[]>(`/api/v1/review/sessions/${encodeURIComponent(sessionId)}/assistant/messages`, signal);

/** Asks, and gives out the pieces of the answer as they arrive. Throws an ApiError if the question is refused. */
export async function* ask(sessionId: string, text: string, signal: AbortSignal): AsyncGenerator<TutorEvent> {
  const response = await request(path(sessionId), {
    method: 'POST',
    body: JSON.stringify({ text }),
    headers: { 'Content-Type': 'application/json', Accept: 'text/event-stream, application/problem+json' },
    signal,
  });
  yield* readEvents(response.body!);
}

/** EventSource can only send GET requests, so we read the Server-Sent Events ourselves. */
export async function* readEvents(body: ReadableStream<Uint8Array>): AsyncGenerator<TutorEvent> {
  const reader = body.getReader();
  const decoder = new TextDecoder();
  let rest = '';
  try {
    for (;;) {
      const { done, value } = await reader.read();
      if (done) {
        return;
      }
      rest += decoder.decode(value, { stream: true });
      let end: number;
      while ((end = rest.indexOf('\n\n')) >= 0) {
        const lines = rest.slice(0, end).split('\n');
        rest = rest.slice(end + 2);
        const name = lines.find((line) => line.startsWith('event:'))?.slice(6).trim();
        const data = lines
          .filter((line) => line.startsWith('data:'))
          .map((line) => line.slice(5))
          .join('\n');
        if (name && data) {
          yield { type: name, ...JSON.parse(data) } as TutorEvent;
        }
      }
    }
  } finally {
    await reader.cancel().catch(() => {}); // also stops the tutor, if we leave early
  }
}
