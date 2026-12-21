import { Markdown } from '../components/Markdown';
import type { ChatMessage } from './api';

type Shown = Pick<ChatMessage, 'role' | 'content'> & { createdAt?: string };

const NAMES = { USER: 'You', ASSISTANT: 'Tutor' };

/** @param person how the person who asks is called; "You" by default */
export function Messages({ messages, person = NAMES.USER }: { messages: Shown[]; person?: string }) {
  return (
    <ol className="chat" aria-label="Messages">
      {messages.map(({ role, content, createdAt }, index) =>
        role === 'TOOL' ? (
          <li key={index} className="read">
            The tutor read {content}
          </li>
        ) : (
          <li key={index} className={role === 'USER' ? 'question' : 'answer'}>
            <strong>{role === 'USER' ? person : NAMES[role]}</strong>
            {createdAt && <small> {new Date(createdAt).toLocaleTimeString()}</small>}
            {role === 'USER' ? <p className="asked">{content}</p> : <Markdown text={content} />}
          </li>
        ),
      )}
    </ol>
  );
}
