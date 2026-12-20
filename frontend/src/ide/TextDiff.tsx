import { DiffEditor } from '@monaco-editor/react';
import { useState } from 'react';
import './monaco';
import { useDarkMode } from './useDarkMode';

let count = 0;

/** Two versions of a file next to each other. */
export function TextDiff({ path, original, modified }: { path: string; original: string; modified: string }) {
  const theme = useDarkMode() ? 'vs-dark' : 'light';
  // Monaco finds the language through the end of the address. Each address exists only once.
  const [number] = useState(() => ++count);
  const address = (side: string) => `${side}://${number}/${encodeURI(path)}`;
  return (
    <DiffEditor
      original={original}
      modified={modified}
      originalModelPath={address('before')}
      modifiedModelPath={address('after')}
      theme={theme}
      options={{ readOnly: true, automaticLayout: true, minimap: { enabled: false } }}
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
  );
}
