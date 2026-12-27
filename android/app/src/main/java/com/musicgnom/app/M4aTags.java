package com.musicgnom.app;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;

/** Add iTunes-style tags only to our own newly finalized MediaMuxer output. */
final class M4aTags {
    private M4aTags() {}

    static String filename(String title) {
        String clean = title.replaceAll("[\\p{Cntrl}/\\\\:*?\"<>|]", "_").trim();
        if (clean.isEmpty()) return "audio.m4a";
        int length = Math.min(60, clean.codePointCount(0, clean.length()));
        return clean.substring(0, clean.offsetByCodePoints(0, length)) + ".m4a";
    }

    private static byte[] box(String name, byte[]... parts) throws IOException {
        int size = 8;
        for (byte[] part : parts) size += part.length;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(size);
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeInt(size);
        out.writeBytes(name);
        for (byte[] part : parts) out.write(part);
        return bytes.toByteArray();
    }

    private static byte[] item(String name, int format, byte[] bytes) throws IOException {
        if (bytes == null || bytes.length == 0) return new byte[0];
        return box(name, box("data", new byte[] {0, 0, 0, (byte) format, 0, 0, 0, 0}, bytes));
    }

    static void write(File output, String title, String artist, String album, byte[] jpeg) throws IOException {
        byte[] list = box("ilst",
            item("\u00a9nam", 1, title.getBytes(StandardCharsets.UTF_8)),
            item("\u00a9ART", 1, artist.getBytes(StandardCharsets.UTF_8)),
            item("\u00a9alb", 1, album.getBytes(StandardCharsets.UTF_8)),
            item("covr", 13, jpeg));
        byte[] handler = box("hdlr", new byte[8], "mdirappl".getBytes(StandardCharsets.US_ASCII), new byte[9]);
        byte[] tags = box("udta", box("meta", new byte[4], handler, list));
        try (RandomAccessFile file = new RandomAccessFile(output, "rw")) {
            long length = file.length();
            for (long pos = 0; pos <= length - 8;) {
                file.seek(pos);
                long size = Integer.toUnsignedLong(file.readInt());
                int type = file.readInt();
                boolean large = size == 1;
                if (large) size = file.readLong();
                if (size < (large ? 16 : 8) || size > length - pos) throw new IOException("Invalid MP4 box");
                if (type == 0x6d6f6f76) { // moov
                    if (large || size + tags.length > Integer.MAX_VALUE) throw new IOException("Unsupported movie header");
                    long start = pos;
                    if (pos + size != length) {
                        // Fast-start output has audio after moov. Never shift mdat or its sample offsets.
                        file.seek(pos + 4);
                        file.writeBytes("free");
                        start = length;
                        byte[] buffer = new byte[32768];
                        for (long copied = 8; copied < size;) {
                            int count = (int) Math.min(buffer.length, size - copied);
                            file.seek(pos + copied);
                            file.readFully(buffer, 0, count);
                            file.seek(start + copied);
                            file.write(buffer, 0, count);
                            copied += count;
                        }
                    }
                    file.seek(start);
                    file.writeInt((int) size + tags.length);
                    file.writeBytes("moov");
                    file.seek(start + size);
                    file.write(tags);
                    return;
                }
                pos += size;
            }
            throw new IOException("Missing MP4 movie header");
        }
    }
}
