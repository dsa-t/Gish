package ru.exlmoto.gish;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.Charset;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Random access to a ZIP file through a channel: content URIs have no path for java.util.zip.ZipFile.
 */
final class GishZip {
    private static final int END_SIGNATURE = 0x06054b50;
    private static final int CENTRAL_SIGNATURE = 0x02014b50;
    private static final int LOCAL_SIGNATURE = 0x04034b50;
    private static final int MAX_FILE_SIZE = 256 * 1024 * 1024;

    private static final class Entry {
        int flags;
        int method;
        long compressedSize;
        long size;
        long offset;
    }

    private final FileChannel channel;
    private final Map<String, Entry> entries = new HashMap<>();

    GishZip(FileChannel channel) throws IOException {
        this.channel = channel;

        long length = channel.size();
        int tailSize = (int) Math.min(length, 22 + 0xffff);
        ByteBuffer tail = read(length - tailSize, tailSize);
        int end = tailSize - 22;
        while (end >= 0 && tail.getInt(end) != END_SIGNATURE) {
            end--;
        }
        if (end < 0) {
            throw new IOException("Not a ZIP file");
        }
        int count = tail.getShort(end + 10) & 0xffff;
        long directorySize = tail.getInt(end + 12) & 0xffffffffL;
        long directoryOffset = tail.getInt(end + 16) & 0xffffffffL;
        // Data may be prepended to an archive, so locate the directory relative to its end.
        long start = length - tailSize + end - directorySize;
        long shift = start - directoryOffset;
        if (count == 0xffff || directorySize > MAX_FILE_SIZE || start < 0 || shift < 0) {
            throw new IOException("Unsupported or damaged ZIP file");
        }

        ByteBuffer directory = read(start, (int) directorySize);
        int position = 0;
        for (int i = 0; i < count; i++) {
            if (position + 46 > directory.limit() || directory.getInt(position) != CENTRAL_SIGNATURE) {
                throw new IOException("Damaged ZIP directory");
            }
            Entry entry = new Entry();
            entry.flags = directory.getShort(position + 8) & 0xffff;
            entry.method = directory.getShort(position + 10) & 0xffff;
            entry.compressedSize = directory.getInt(position + 20) & 0xffffffffL;
            entry.size = directory.getInt(position + 24) & 0xffffffffL;
            int nameLength = directory.getShort(position + 28) & 0xffff;
            int extraLength = directory.getShort(position + 30) & 0xffff;
            int commentLength = directory.getShort(position + 32) & 0xffff;
            entry.offset = (directory.getInt(position + 42) & 0xffffffffL) + shift;
            if (position + 46 + nameLength > directory.limit()) {
                throw new IOException("Damaged ZIP directory");
            }
            byte[] name = new byte[nameLength];
            directory.position(position + 46);
            directory.get(name);
            entries.put(new String(name, Charset.forName("UTF-8")).replace('\\', '/'), entry);
            position += 46 + nameLength + extraLength + commentLength;
        }
    }

    /** Names of all entries; directory entries end with a slash. */
    Set<String> names() {
        return entries.keySet();
    }

    byte[] read(String name) throws IOException {
        Entry entry = entries.get(name);
        if (entry == null) {
            throw new IOException("No such file in ZIP: " + name);
        }
        if ((entry.flags & 1) != 0 || (entry.method != 0 && entry.method != 8)) {
            throw new IOException("Encrypted or unsupported compression in ZIP: " + name);
        }
        if (entry.size > MAX_FILE_SIZE || entry.compressedSize > MAX_FILE_SIZE) {
            throw new IOException("File in ZIP is too large: " + name);
        }
        ByteBuffer header = read(entry.offset, 30);
        if (header.getInt(0) != LOCAL_SIGNATURE) {
            throw new IOException("Damaged ZIP entry: " + name);
        }
        long data = entry.offset + 30 + (header.getShort(26) & 0xffff) + (header.getShort(28) & 0xffff);
        byte[] compressed = read(data, (int) entry.compressedSize).array();
        if (entry.method == 0) {
            return compressed;
        }

        Inflater inflater = new Inflater(true);
        try {
            inflater.setInput(compressed);
            ByteArrayOutputStream output = new ByteArrayOutputStream((int) entry.size);
            byte[] buffer = new byte[32768];
            while (!inflater.finished() && output.size() <= entry.size) {
                int count = inflater.inflate(buffer);
                if (count == 0 && !inflater.finished()) {
                    break;
                }
                output.write(buffer, 0, count);
            }
            if (!inflater.finished() || output.size() != entry.size) {
                throw new IOException("Damaged ZIP entry: " + name);
            }
            return output.toByteArray();
        } catch (DataFormatException e) {
            throw new IOException("Damaged ZIP entry: " + name, e);
        } finally {
            inflater.end();
        }
    }

    private ByteBuffer read(long position, int size) throws IOException {
        if (position < 0) {
            throw new IOException("Damaged ZIP file");
        }
        ByteBuffer buffer = ByteBuffer.allocate(size);
        while (buffer.hasRemaining()) {
            if (channel.read(buffer, position + buffer.position()) < 0) {
                throw new IOException("Truncated ZIP file");
            }
        }
        buffer.flip();
        return buffer.order(ByteOrder.LITTLE_ENDIAN);
    }
}
