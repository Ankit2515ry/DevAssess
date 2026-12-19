import { FitAddon } from '@xterm/addon-fit';
import { Terminal } from '@xterm/xterm';
import '@xterm/xterm/css/xterm.css';
import { useEffect, useRef } from 'react';
import type { StreamClient } from './stream';
import { useDarkMode } from './useDarkMode';

const DARK = { background: '#14181e', foreground: '#e4e8ee', cursor: '#e4e8ee', selectionBackground: '#3b5170' };
const LIGHT = { background: '#ffffff', foreground: '#1c2430', cursor: '#1c2430', selectionBackground: '#b9d3f8' };

interface Props {
  stream: StreamClient;
  termId: number;
  visible: boolean;
}

/** xterm.js draws the terminal. The shell itself runs in tmux, in the sandbox. */
export default function TerminalView({ stream, termId, visible }: Props) {
  const element = useRef<HTMLDivElement>(null);
  const terminal = useRef<Terminal>(null);
  const dark = useDarkMode();

  useEffect(() => {
    const xterm = new Terminal({ fontSize: 13, scrollback: 0, cursorBlink: true, macOptionIsMeta: true });
    const fit = new FitAddon();
    const encoder = new TextEncoder();
    let ended = false;
    terminal.current = xterm;
    xterm.loadAddon(fit);
    xterm.open(element.current!);

    const open = () => {
      ended = false;
      fit.fit();
      stream.send({ type: 'term.open', termId, cols: xterm.cols, rows: xterm.rows });
    };
    const cleanups = [
      stream.onOutput(termId, (bytes) => xterm.write(bytes)),
      stream.onMessage((message) => {
        if (message.type === 'ready') {
          clearTimeout(first);
          xterm.reset(); // tmux draws the whole screen again
          open();
        } else if (message.type === 'term.exit' && message.termId === termId) {
          ended = true;
          xterm.write('\r\n\x1b[2mThis terminal is closed. Press Enter to open it again.\x1b[0m\r\n');
        }
      }),
    ];
    const typed = xterm.onData((data) => {
      if (!ended) {
        stream.sendInput(termId, encoder.encode(data));
      } else if (data === '\r') {
        xterm.reset();
        open();
      }
    });
    const binary = xterm.onBinary((data) => {
      stream.sendInput(termId, Uint8Array.from(data, (letter) => letter.charCodeAt(0)));
    });
    const resized = xterm.onResize(({ cols, rows }) => stream.send({ type: 'term.resize', termId, cols, rows }));
    const observer = new ResizeObserver(() => {
      if (element.current?.offsetParent) {
        fit.fit(); // only while it is visible: a hidden element has no size
      }
    });
    observer.observe(element.current!);
    // Not immediately: during development React creates every component twice. tmux asks each new
    // terminal for its type, and a second answer would end up as text in the shell.
    const first = setTimeout(() => stream.status === 'open' && open());
    return () => {
      clearTimeout(first);
      cleanups.forEach((cleanup) => cleanup());
      [typed, binary, resized, xterm].forEach((part) => part.dispose());
      observer.disconnect();
    };
  }, [stream, termId]);

  useEffect(() => {
    terminal.current!.options.theme = dark ? DARK : LIGHT;
  }, [dark]);
  useEffect(() => {
    if (visible) {
      terminal.current!.focus();
    }
  }, [visible]);

  return <div ref={element} className="terminal-view" hidden={!visible} />;
}
