import { Editor } from '@monaco-editor/react';
import type { editor } from 'monaco-editor';
import { useEffect, useRef, useState } from 'react';
import '../ide/monaco';
import type { Op } from '../ide/recorder';
import { useDarkMode } from '../ide/useDarkMode';

/** A file at one moment of the replay, with the newest change marked. */
export default function ReplayText({ path, text, change }: { path: string; text: string; change: Op | null }) {
  const [view, setView] = useState<editor.IStandaloneCodeEditor | null>(null);
  const marks = useRef<editor.IEditorDecorationsCollection | null>(null);
  useEffect(() => {
    const model = view?.getModel();
    if (!view || !model) {
      return;
    }
    marks.current ??= view.createDecorationsCollection();
    if (!change) {
      marks.current.clear();
      return;
    }
    const from = model.getPositionAt(change.from);
    const to = model.getPositionAt(change.from + change.text.length);
    const range = { startLineNumber: from.lineNumber, startColumn: from.column, endLineNumber: to.lineNumber, endColumn: to.column };
    marks.current.set([{ range, options: { className: 'replay-change' } }]);
    view.revealPositionInCenterIfOutsideViewport(to);
  }, [view, text, change]);
  return (
    <Editor
      path={`replay:///${encodeURI(path)}`}
      value={text}
      theme={useDarkMode() ? 'vs-dark' : 'light'}
      options={{ readOnly: true, minimap: { enabled: false }, automaticLayout: true, fontSize: 14 }}
      onMount={setView}
    />
  );
}
