import { DiffEditor, Editor } from '@monaco-editor/react';
import { useEffect, useRef, useState } from 'react';
import type { Documents, OpenFile } from './documents';
import { forget, uriOf } from './monaco';
import { useDarkMode } from './useDarkMode';

interface Props {
  documents: Documents;
  files: OpenFile[];
  active: string | null;
  onSelect: (path: string) => void;
  onClose: (path: string) => void;
}

export default function EditorPane({ documents, files, active, onSelect, onClose }: Props) {
  const theme = useDarkMode() ? 'vs-dark' : 'light';
  const [comparing, setComparing] = useState(false);
  const file = files.find((f) => f.path === active);
  const activePath = useRef(active);
  activePath.current = active;

  // Monaco keeps a model (text and undo history) for each file. Remove those of closed files.
  const known = useRef<string[]>([]);
  useEffect(() => {
    const paths = files.map((f) => f.path);
    known.current.filter((path) => !paths.includes(path)).forEach(forget);
    known.current = paths;
  }, [files]);
  useEffect(() => () => known.current.forEach(forget), []);

  useEffect(() => {
    if (!file?.conflict) {
      setComparing(false);
    }
  }, [file?.conflict]);

  return (
    <section className="editor" aria-label="Editor">
      <div className="tabs" role="tablist" aria-label="Open files">
        {files.map((f) => (
          <span key={f.path} className={f.path === active ? 'tab selected' : 'tab'}>
            <button type="button" role="tab" aria-selected={f.path === active} title={f.path} onClick={() => onSelect(f.path)}>
              {f.path.slice(f.path.lastIndexOf('/') + 1)}
              {f.dirty && (
                <span className="unsaved" aria-label="not saved">
                  {' '}
                  ●
                </span>
              )}
            </button>
            <button type="button" aria-label={`Close ${f.path}`} onClick={() => onClose(f.path)}>
              ×
            </button>
          </span>
        ))}
      </div>
      {file?.conflict && (
        <div role="alert" className="conflict">
          <span>
            {file.conflict.version === null
              ? 'This file was deleted on disk, but you have changes here.'
              : 'This file changed on disk, and you have changes here too.'}
          </span>
          <button type="button" onClick={() => void documents.keepMine(file.path)}>
            Keep mine
          </button>
          <button type="button" onClick={() => documents.takeDisk(file.path)}>
            Take disk version
          </button>
          {file.conflict.version !== null && (
            <button type="button" aria-pressed={comparing} onClick={() => setComparing(!comparing)}>
              Compare
            </button>
          )}
        </div>
      )}
      {file?.error && file.state === 'ready' && (
        <p role="alert" className="conflict">
          Not saved: {file.error}
        </p>
      )}
      <div className="editor-body">
        {!file && <p className="hint">Choose a file on the left.</p>}
        {file?.state === 'loading' && <p className="hint">Loading…</p>}
        {file?.state === 'failed' && (
          <p className="hint" role="alert">
            {file.error}
          </p>
        )}
        {file?.state === 'binary' && <p className="hint">This file is not text, so it cannot be shown here.</p>}
        {file?.state === 'ready' &&
          (comparing && file.conflict ? (
            <DiffEditor
              original={file.conflict.text}
              modified={file.text}
              theme={theme}
              options={{ readOnly: true, automaticLayout: true }}
              keepCurrentOriginalModel
              keepCurrentModifiedModel
              onMount={(editor) => {
                // The library would delete both texts before the editor, and Monaco then reports an error
                const texts = editor.getModel();
                editor.onDidDispose(() =>
                  queueMicrotask(() => {
                    texts?.original.dispose();
                    texts?.modified.dispose();
                  }),
                );
              }}
            />
          ) : (
            <Editor
              path={uriOf(file.path).toString()}
              value={file.text}
              theme={theme}
              keepCurrentModel
              options={{ minimap: { enabled: false }, automaticLayout: true, fontSize: 14, fixedOverflowWidgets: true }}
              onChange={(text) => documents.edit(file.path, text ?? '')}
              onMount={(editor, monaco) => {
                const save = () => activePath.current && void documents.flush(activePath.current);
                editor.onDidBlurEditorWidget(save);
                editor.addCommand(monaco.KeyMod.CtrlCmd | monaco.KeyCode.KeyS, save);
              }}
            />
          ))}
      </div>
    </section>
  );
}
