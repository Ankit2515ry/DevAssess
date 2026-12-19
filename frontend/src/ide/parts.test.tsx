import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { expect, test, vi } from 'vitest';
import { matches, type TreeEntry } from './files';
import { buildTree, FileTree } from './FileTree';
import { TestPanel } from './TestPanel';
import { nextRun, type TestRun } from './tests';

const folder = (path: string): TreeEntry => ({ path, type: 'directory', size: 0, sha256: null, change: null });
const file = (path: string, change: TreeEntry['change'] = null): TreeEntry => ({
  path,
  type: 'file',
  size: 1,
  sha256: 'x',
  change,
});

test.each([
  ['src/**', 'src/main/A.java', true],
  ['src/**', 'pom.xml', false],
  ['src/**', 'other/src/A.java', false],
  ['**/*.java', 'A.java', true],
  ['**/*.java', 'a/b/A.java', true],
  ['*.xml', 'a/pom.xml', false],
  ['pom.xml', 'pomxxml', false],
])('pattern %s and path %s: %s', (pattern, path, expected) => {
  expect(matches(pattern, path)).toBe(expected);
});

test('the tree puts folders first and joins folders that contain only one folder', () => {
  const tree = buildTree([file('a.txt'), folder('src'), folder('src/main'), file('src/main/B.java'), folder('empty')]);

  expect(tree.map((node) => node.name)).toEqual(['empty', 'src/main', 'a.txt']);
  expect(tree[1]!.children.map((node) => node.path)).toEqual(['src/main/B.java']);
});

function showTree(props: Partial<Parameters<typeof FileTree>[0]> = {}) {
  const actions = { onOpen: vi.fn(), onCreate: vi.fn(), onRename: vi.fn(), onDelete: vi.fn() };
  render(
    <FileTree
      entries={[folder('src'), file('src/A.java', 'MODIFIED'), file('pom.xml')]}
      selected="src/A.java"
      isLocked={(path) => path === 'pom.xml'}
      {...actions}
      {...props}
    />,
  );
  return actions;
}

test('files show their badges, open with a click, and folders can be closed', async () => {
  const { onOpen } = showTree();
  expect(screen.getByRole('button', { name: /A\.java/ })).toHaveTextContent('M');
  expect(screen.getByRole('button', { name: /pom\.xml/ })).toContainElement(
    screen.getByRole('img', { name: 'Does not count for grading' }),
  );

  await userEvent.click(screen.getByRole('button', { name: /pom\.xml/ }));
  expect(onOpen).toHaveBeenCalledWith('pom.xml');
  await userEvent.click(screen.getByRole('button', { name: /src/ }));
  expect(screen.queryByRole('button', { name: /A\.java/ })).not.toBeInTheDocument();
});

test('a new file starts in the folder of the selected one, and a refusal is shown', async () => {
  const onCreate = vi.fn().mockRejectedValue(new Error('The file exists.'));
  showTree({ onCreate });
  await userEvent.click(screen.getByRole('button', { name: 'New file' }));
  await userEvent.type(screen.getByLabelText('Path of the new file'), 'B.java{Enter}');

  expect(onCreate).toHaveBeenCalledWith('src/B.java');
  expect(await screen.findByRole('alert')).toHaveTextContent('The file exists.');
});

const start: TestRun = { runId: null, running: false, output: '', result: null, error: '' };

test('output of a new run replaces the old one, and a replay does not repeat it', () => {
  let run = nextRun(start, { type: 'test.output', runId: '1', chunk: 'a' });
  run = nextRun(run, { type: 'test.output', runId: '1', chunk: 'b' });
  expect(run.output).toBe('ab');
  run = nextRun(run, { type: 'test.output', runId: '1', chunk: 'ab', replay: true });
  expect(run.output).toBe('ab');
  run = nextRun(run, { type: 'test.output', runId: '2', chunk: 'new' });
  expect(run).toMatchObject({ runId: '2', output: 'new', running: true });
});

test('results show names and messages', () => {
  const run = nextRun(start, {
    type: 'test.result',
    runId: '1',
    outcome: 'FINISHED',
    passed: 1,
    failed: 1,
    tests: [
      { suite: 'a.TodoTest', name: 'works', status: 'PASSED', message: null, durationMs: 5 },
      { suite: 'a.TodoTest', name: 'rejects', status: 'FAILED', message: 'expected 400', durationMs: 7 },
    ],
  });
  render(<TestPanel run={run} onRun={() => {}} />);

  expect(screen.getByRole('status')).toHaveTextContent('1 passed, 1 failed');
  expect(screen.getByText('expected 400')).toBeVisible();
});

test('when nothing compiles, the panel points to the output', () => {
  render(
    <TestPanel
      run={{
        ...start,
        output: '\x1b[31mCOMPILATION ERROR\x1b[0m',
        result: { type: 'test.result', runId: '1', outcome: 'FINISHED', passed: 0, failed: 0, tests: [] },
      }}
      onRun={() => {}}
    />,
  );
  expect(screen.getByRole('status')).toHaveTextContent('No test ran');
  expect(screen.getByText('COMPILATION ERROR')).toBeVisible();
});
