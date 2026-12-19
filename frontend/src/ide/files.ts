import { request } from '../api/http';

export interface TreeEntry {
  path: string;
  type: 'file' | 'directory' | 'other';
  size: number;
  sha256: string | null;
  change: 'NEW' | 'MODIFIED' | null;
}

export interface Tree {
  entries: TreeEntry[];
  truncated: boolean;
}

/** null means that the text is not UTF-8, for example a picture. */
export interface LoadedFile {
  text: string | null;
  version: string;
}

/** The file API of one session. A "version" is the hash of the content, the ETag without quotes. */
export interface FileApi {
  tree(signal?: AbortSignal): Promise<Tree>;
  read(path: string): Promise<LoadedFile>;
  /** @param version the version that we have seen, or null for a new file. @returns the new version */
  write(path: string, text: string, version: string | null): Promise<string>;
  remove(path: string, version: string | null): Promise<void>;
  move(from: string, to: string): Promise<void>;
}

export function fileApi(sessionId: string): FileApi {
  const base = `/api/v1/sessions/${encodeURIComponent(sessionId)}`;
  const url = (path: string) => `${base}/files/${path.split('/').map(encodeURIComponent).join('/')}`;
  const versionOf = (response: Response) => (response.headers.get('ETag') ?? '').replace(/^W\/|"/g, '');
  const ifMatch = (version: string | null): Record<string, string> => (version ? { 'If-Match': `"${version}"` } : {});
  return {
    async tree(signal) {
      return (await (await request(`${base}/tree`, { signal })).json()) as Tree;
    },
    async read(path) {
      const response = await request(url(path), { headers: { Accept: '*/*' }, cache: 'no-store' });
      const bytes = await response.arrayBuffer();
      let text: string | null = null;
      try {
        text = new TextDecoder('utf-8', { fatal: true, ignoreBOM: true }).decode(bytes);
      } catch {
        // not text
      }
      return { text: text?.includes('\0') ? null : text, version: versionOf(response) };
    },
    async write(path, text, version) {
      const headers = { 'Content-Type': 'application/octet-stream', ...ifMatch(version) };
      return versionOf(await request(url(path), { method: 'PUT', body: text, headers }));
    },
    async remove(path, version) {
      await request(url(path), { method: 'DELETE', headers: ifMatch(version) });
    },
    async move(from, to) {
      const headers = { 'Content-Type': 'application/json' };
      await request(`${base}/files:move`, { method: 'POST', body: JSON.stringify({ from, to }), headers });
    },
  };
}

/**
 * Does a pattern such as src/** match this path? "**" stands for any folders, "*" for a name.
 * This is only for the padlock: grading decides again, on the server.
 */
export function matches(pattern: string, path: string): boolean {
  const regex = pattern
    .split(/(\*\*\/|\*\*|\*)/)
    .map((part) =>
      part === '**/' ? '(?:.*/)?' : part === '**' ? '.*' : part === '*' ? '[^/]*' : part.replace(/[.+?^${}()|[\]\\]/g, '\\$&'),
    )
    .join('');
  return new RegExp(`^${regex}$`).test(path);
}
