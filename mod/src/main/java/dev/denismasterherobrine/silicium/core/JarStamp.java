package dev.denismasterherobrine.silicium.core;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.zip.CRC32C;
import dev.denismasterherobrine.silicium.platform.Platform;

// The coremod jar has its own copy: keep the two in sync.
public final class JarStamp {
    private static final int END_SIGNATURE = 0x06054b50;
    private static final int END_SIZE = 22;
    private static final int MAX_COMMENT = 0xFFFF;

    private JarStamp() {
    }

    public static String of(Path file) throws IOException {
        return of(file, Platform.gameDir());
    }

    public static String of(Path file, Path gameFolder) throws IOException {
        long size = Files.size(file);
        Path absolute = file.toAbsolutePath().normalize();
        if (file.getFileSystem() == FileSystems.getDefault() && !absolute.startsWith(gameFolder.toAbsolutePath().normalize())) {
            String list = fileList(absolute, size);
            if (list != null) {
                return size + "|" + list;
            }
        }
        return size + "|" + Files.getLastModifiedTime(file).toMillis();
    }

    public static String nested(Path file) throws IOException {
        long size = Files.size(file);
        try (SeekableByteChannel channel = Files.newByteChannel(file, StandardOpenOption.READ)) {
            String list = fileList(channel, size);
            return list == null ? null : size + "|" + list;
        }
    }

    private static String fileList(Path file, long size) throws IOException {
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
            return fileList(channel, size);
        }
    }

    private static String fileList(SeekableByteChannel channel, long size) throws IOException {
        if (size < END_SIZE) {
            return null;
        }
        {
            ByteBuffer tail = read(channel, Math.max(0, size - END_SIZE - MAX_COMMENT), size);
            for (int at = tail.limit() - END_SIZE; at >= 0; at--) {
                if (tail.getInt(at) != END_SIGNATURE || at + END_SIZE + (tail.getShort(at + 20) & 0xFFFF) != tail.limit()) {
                    continue;
                }
                long length = tail.getInt(at + 12) & 0xFFFFFFFFL;
                long start = tail.getInt(at + 16) & 0xFFFFFFFFL;
                long end = size - tail.limit() + at;
                if (length == 0 || length > 64L << 20 || start + length > end) {
                    return null;
                }
                CRC32C crc = new CRC32C();
                crc.update(read(channel, start, start + length));
                return "list" + Long.toHexString(length) + '-' + Long.toHexString(crc.getValue());
            }
        }
        return null;
    }

    private static ByteBuffer read(SeekableByteChannel channel, long from, long to) throws IOException {
        ByteBuffer buffer = ByteBuffer.allocate((int) (to - from)).order(ByteOrder.LITTLE_ENDIAN);
        while (buffer.hasRemaining()) {
            if (channel.position(from + buffer.position()).read(buffer) < 0) {
                throw new IOException("the file ended early");
            }
        }
        return buffer.flip();
    }
}
