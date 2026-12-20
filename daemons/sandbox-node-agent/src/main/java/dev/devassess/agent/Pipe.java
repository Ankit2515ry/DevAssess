package dev.devassess.agent;

import java.io.IOException;
import java.io.InputStream;
import java.net.SocketTimeoutException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Bytes on their way from one thread to another, like a pipe between two processes. If the reader
 * is slow, the writer waits.
 */
class Pipe extends InputStream {

    private static final byte[] END = {};

    private final BlockingQueue<byte[]> queue = new ArrayBlockingQueue<>(64);
    private volatile boolean closed;
    private volatile long timeoutMs = Long.MAX_VALUE;
    private byte[] current = {};
    private int position;

    /** Waits while the pipe is full. @return false if nobody reads any more */
    boolean write(byte[] bytes) throws InterruptedException {
        while (!closed) {
            if (bytes.length == 0 || queue.offer(bytes, 1, TimeUnit.SECONDS)) {
                return true;
            }
        }
        return false;
    }

    /** No more bytes will come. What is in the pipe can still be read. */
    void end() {
        try {
            while (!closed && !queue.offer(END, 1, TimeUnit.SECONDS)) {
                // full: wait for the reader
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            close();
        }
    }

    /** How long a read may wait for the next bytes. */
    void timeout(long ms) {
        timeoutMs = ms;
    }

    @Override
    public int read() throws IOException {
        byte[] one = new byte[1];
        return read(one, 0, 1) == -1 ? -1 : one[0] & 0xff;
    }

    @Override
    public int read(byte[] target, int offset, int length) throws IOException {
        if (length == 0) {
            return 0;
        }
        long started = System.nanoTime();
        while (position == current.length) {
            if (current == END) {
                return -1;
            }
            byte[] next;
            try {
                next = queue.poll(Math.min(timeoutMs, 1000), TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted", e);
            }
            if (next != null) {
                current = next;
                position = 0;
            } else if (closed) {
                current = END;
                position = 0;
            } else if (TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started) >= timeoutMs) {
                throw new SocketTimeoutException("No bytes for " + timeoutMs + " ms");
            }
        }
        int count = Math.min(length, current.length - position);
        System.arraycopy(current, position, target, offset, count);
        position += count;
        return count;
    }

    /** The reader has gone, or both sides should stop. */
    @Override
    public void close() {
        closed = true;
        queue.clear();
        queue.offer(END);
    }
}
