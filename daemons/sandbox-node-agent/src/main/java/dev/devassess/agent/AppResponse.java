package dev.devassess.agent;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The HTTP answer of a program in a sandbox. The program is written by the candidate, so nothing in
 * it is trusted: not the lengths, not the format.
 *
 * @param body null if there is none; otherwise it ends where the answer ends
 */
record AppResponse(int status, List<Header> headers, InputStream body) {

    record Header(String name, String value) {
    }

    private static final int MAX_HEAD = 64 * 1024;

    static class BadResponse extends IOException {
        BadResponse(String message) {
            super(message);
        }
    }

    /** @return null if the program closed the connection without any answer */
    static AppResponse read(InputStream in, boolean answerToHead) throws IOException {
        while (true) {
            List<String> head = head(in);
            if (head == null) {
                return null;
            }
            String[] first = head.getFirst().split(" ", 3);
            if (first.length < 2 || !first[0].startsWith("HTTP/1.") || !first[1].matches("[1-5][0-9][0-9]")) {
                throw new BadResponse("This is not an HTTP answer");
            }
            int status = Integer.parseInt(first[1]);
            if (status < 200 && status != 101) {
                continue;   // "100 Continue": the real answer follows
            }
            List<Header> headers = new ArrayList<>();
            for (String line : head.subList(1, head.size())) {
                int colon = line.indexOf(':');
                if (colon < 1 || !line.substring(0, colon).matches("[A-Za-z0-9!#$%&'*+.^_`|~-]+")) {
                    throw new BadResponse("A header is not valid");
                }
                headers.add(new Header(line.substring(0, colon), line.substring(colon + 1).strip()));
            }
            return new AppResponse(status, headers, body(in, status, headers, answerToHead));
        }
    }

    String header(String name) {
        return header(headers, name);
    }

    private static String header(List<Header> headers, String name) {
        return headers.stream().filter(h -> h.name().equalsIgnoreCase(name)).map(Header::value).findFirst()
                .orElse(null);
    }

    private static List<String> head(InputStream in) throws IOException {
        List<String> lines = new ArrayList<>();
        int total = 0;
        while (true) {
            String line = line(in, MAX_HEAD - total);
            if (line == null) {
                if (lines.isEmpty()) {
                    return null;
                }
                throw new BadResponse("The answer ended too early");
            }
            total += line.length() + 2;
            if (!line.isEmpty()) {
                lines.add(line);
            } else if (!lines.isEmpty()) {
                return lines;
            }
        }
    }

    private static String line(InputStream in, int max) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) != '\n') {
            if (b == -1) {
                return line.size() == 0 ? null : line.toString(StandardCharsets.ISO_8859_1);
            }
            if (line.size() >= max) {
                throw new BadResponse("The headers are too large");
            }
            if (b != '\r') {
                line.write(b);
            }
        }
        return line.toString(StandardCharsets.ISO_8859_1);
    }

    private static InputStream body(InputStream in, int status, List<Header> headers, boolean answerToHead)
            throws BadResponse {
        if (answerToHead || status == 101 || status == 204 || status == 304) {
            return null;
        }
        String encoding = header(headers, "Transfer-Encoding");
        if (encoding != null) {
            if (!encoding.equalsIgnoreCase("chunked")) {
                throw new BadResponse("Transfer-Encoding " + encoding + " is not supported");
            }
            return new Chunked(in);
        }
        String length = header(headers, "Content-Length");
        if (length == null) {
            return in;   // until the program closes the connection
        }
        if (!length.matches("[0-9]{1,18}")) {
            throw new BadResponse("Content-Length is not valid");
        }
        return new Limited(in, Long.parseLong(length));
    }

    private static class Limited extends InputStream {

        private final InputStream in;
        private long left;

        Limited(InputStream in, long left) {
            this.in = in;
            this.left = left;
        }

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) == -1 ? -1 : one[0] & 0xff;
        }

        @Override
        public int read(byte[] target, int offset, int length) throws IOException {
            if (left == 0) {
                return -1;
            }
            int count = in.read(target, offset, (int) Math.min(length, left));
            if (count == -1) {
                throw new BadResponse("The answer ended too early");
            }
            left -= count;
            return count;
        }
    }

    /** "chunked" means: each part starts with its size in hexadecimal; a part of size 0 is the end. */
    private static class Chunked extends InputStream {

        private final InputStream in;
        private InputStream part = InputStream.nullInputStream();
        private boolean first = true;
        private boolean ended;

        Chunked(InputStream in) {
            this.in = in;
        }

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) == -1 ? -1 : one[0] & 0xff;
        }

        @Override
        public int read(byte[] target, int offset, int length) throws IOException {
            while (!ended) {
                int count = part.read(target, offset, length);
                if (count > 0) {
                    return count;
                }
                if (!first) {
                    line(in, 2);   // the line break behind a part
                }
                first = false;
                String size = line(in, 1024);
                size = size == null ? "" : size.split(";", 2)[0].strip();
                if (!size.matches("[0-9A-Fa-f]{1,15}")) {
                    throw new BadResponse("A chunk has no valid size");
                }
                long bytes = Long.parseLong(size, 16);
                ended = bytes == 0;
                part = new Limited(in, bytes);
            }
            return -1;
        }
    }
}
