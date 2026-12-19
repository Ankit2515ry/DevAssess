import { type FormEvent, useMemo, useState } from 'react';
import type { TreeEntry } from './files';

interface Props {
  entries: TreeEntry[];
  selected: string | null;
  isLocked: (path: string) => boolean;
  onOpen: (path: string) => void;
  onCreate: (path: string) => Promise<void>;
  onRename: (from: string, to: string) => Promise<void>;
  onDelete: (path: string) => Promise<void>;
}

interface Node {
  name: string;
  path: string;
  entry?: TreeEntry;
  children: Node[];
}

export function FileTree({ entries, selected, isLocked, onOpen, onCreate, onRename, onDelete }: Props) {
  const tree = useMemo(() => buildTree(entries), [entries]);
  const [closed, setClosed] = useState<ReadonlySet<string>>(new Set());
  const [form, setForm] = useState<{ action: 'create' | 'rename'; path: string } | null>(null);
  const [error, setError] = useState('');

  async function run(action: () => Promise<void>) {
    setError('');
    try {
      await action();
      setForm(null);
    } catch (problem) {
      setError(problem instanceof Error ? problem.message : 'Something went wrong.');
    }
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const path = String(new FormData(event.currentTarget).get('path')).trim();
    if (path && form) {
      void run(() => (form.action === 'create' ? onCreate(path) : onRename(form.path, path)));
    }
  }

  function toggle(path: string) {
    setClosed((previous) => {
      const next = new Set(previous);
      if (!next.delete(path)) {
        next.add(path);
      }
      return next;
    });
  }

  const render = (nodes: Node[]) => (
    <ul>
      {nodes.map((node) =>
        node.entry?.type === 'directory' ? (
          <li key={node.path}>
            <button type="button" aria-expanded={!closed.has(node.path)} onClick={() => toggle(node.path)}>
              <span aria-hidden="true">{closed.has(node.path) ? '▸' : '▾'}</span> {node.name}
            </button>
            {!closed.has(node.path) && render(node.children)}
          </li>
        ) : (
          <li key={node.path}>
            <button
              type="button"
              className={node.path === selected ? 'file selected' : 'file'}
              aria-current={node.path === selected || undefined}
              disabled={node.entry?.type === 'other'}
              title={node.entry?.type === 'other' ? 'Links and special files cannot be opened' : node.path}
              onClick={() => onOpen(node.path)}
            >
              <span className="name">{node.name}</span>
              <Badges entry={node.entry} locked={isLocked(node.path)} />
            </button>
          </li>
        ),
      )}
    </ul>
  );

  return (
    <nav className="files" aria-label="Files">
      <div className="toolbar">
        <button type="button" onClick={() => setForm({ action: 'create', path: folderOf(selected) })}>
          New file
        </button>
        <button type="button" disabled={!selected} onClick={() => setForm({ action: 'rename', path: selected! })}>
          Rename
        </button>
        <button
          type="button"
          disabled={!selected}
          onClick={() => window.confirm(`Delete ${selected}?`) && void run(() => onDelete(selected!))}
        >
          Delete
        </button>
      </div>
      {form && (
        <form key={form.action + form.path} onSubmit={submit}>
          <label>
            {form.action === 'create' ? 'Path of the new file' : 'New path'}
            <input name="path" defaultValue={form.path} autoFocus autoComplete="off" spellCheck={false} />
          </label>
          <button type="submit">{form.action === 'create' ? 'Create' : 'Rename'}</button>
          <button type="button" onClick={() => setForm(null)}>
            Cancel
          </button>
        </form>
      )}
      {error && (
        <p role="alert" className="file-error">
          {error}
        </p>
      )}
      {render(tree)}
    </nav>
  );
}

function Badges({ entry, locked }: { entry?: TreeEntry; locked: boolean }) {
  return (
    <>
      {entry?.change === 'MODIFIED' && (
        <abbr className="badge modified" title="Modified">
          M
        </abbr>
      )}
      {entry?.change === 'NEW' && (
        <abbr className="badge new" title="New">
          U
        </abbr>
      )}
      {locked && (
        <span className="badge" role="img" aria-label="Does not count for grading" title="Does not count for grading">
          🔒
        </span>
      )}
    </>
  );
}

const folderOf = (path: string | null) => (path?.includes('/') ? path.slice(0, path.lastIndexOf('/') + 1) : '');

/** From a flat list to a tree. Folders come first. A folder with only one folder is shown as "a/b". */
export function buildTree(entries: TreeEntry[]): Node[] {
  const root: Node = { name: '', path: '', children: [] };
  const folders = new Map([['', root]]);
  for (const entry of [...entries].sort((a, b) => (a.path < b.path ? -1 : 1))) {
    const cut = entry.path.lastIndexOf('/');
    const node: Node = { name: entry.path.slice(cut + 1), path: entry.path, entry, children: [] };
    (folders.get(cut < 0 ? '' : entry.path.slice(0, cut)) ?? root).children.push(node);
    if (entry.type === 'directory') {
      folders.set(entry.path, node);
    }
  }
  const isFolder = (node: Node) => node.entry?.type === 'directory';
  const tidy = (nodes: Node[]): Node[] =>
    nodes
      .map((node) => {
        let last = node;
        let name = node.name;
        while (isFolder(last) && last.children.length === 1 && isFolder(last.children[0]!)) {
          last = last.children[0]!;
          name += `/${last.name}`;
        }
        return { ...last, name, children: tidy(last.children) };
      })
      .sort((a, b) => Number(isFolder(b)) - Number(isFolder(a)) || a.name.localeCompare(b.name));
  return tidy(root.children);
}
