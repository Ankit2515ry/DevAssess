import { useEffect, useRef, type ReactNode } from 'react';

interface Props {
  title: string;
  /** The rules of this kind of session, as <li>. */
  children: ReactNode;
  accept: string;
  onAccept: () => void;
  onCancel: () => void;
}

/** What somebody agrees to before a session that is recorded. */
export function RulesDialog({ title, children, accept, onAccept, onCancel }: Props) {
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => dialog.current?.showModal(), []);
  return (
    <dialog ref={dialog} className="rules" aria-labelledby="rules-title" onClose={onCancel}>
      <h2 id="rules-title">{title}</h2>
      <ul>{children}</ul>
      <h3>This session is recorded</h3>
      <p>So that a person can review it later, DevAssess stores:</p>
      <ul>
        <li>the files that you open in the editor, and each change in them,</li>
        <li>which changes you pasted,</li>
        <li>when you leave this page and when you come back,</li>
        <li>the commands that you type in the terminals, the test runs, and what you submit,</li>
        <li>your chat with the AI tutor, if the challenge has one.</li>
      </ul>
      <p>
        Do not type real passwords in a terminal: they could be recorded too. Nothing outside of this page is recorded.
        Only administrators can see the recording, and each look at it is logged. It is deleted after 180 days for
        contests, and after one year for timed sessions.
      </p>
      <div className="rules-buttons">
        <button type="button" onClick={() => dialog.current?.close()}>
          Cancel
        </button>
        <button type="button" className="primary" onClick={onAccept}>
          {accept}
        </button>
      </div>
    </dialog>
  );
}
