package dev.denismasterherobrine.silicium.nested;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.MappedByteBuffer;
import java.nio.channels.ClosedChannelException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.NonWritableChannelException;
import java.nio.channels.ReadableByteChannel;
import java.nio.channels.WritableByteChannel;
import java.util.Objects;

// Relative reads use a position per thread: zip file systems read this view from several threads.
final class SharedFileChannel extends FileChannel {
    private static final int PIECE = 64 * 1024;

    private final FileChannel file;
    private final long size;
    private final ThreadLocal<long[]> position = ThreadLocal.withInitial(() -> new long[1]);

    SharedFileChannel(FileChannel file, long size) {
        this.file = file;
        this.size = size;
    }

    private void ensureOpen() throws ClosedChannelException {
        if (!this.isOpen()) {
            throw new ClosedChannelException();
        }
    }

    private int readAt(ByteBuffer dst, long at) throws IOException {
        if (dst.isDirect() || dst.remaining() <= PIECE) {
            return this.file.read(dst, at);
        }
        int total = 0;
        while (dst.hasRemaining()) {
            int limit = dst.limit();
            dst.limit(dst.position() + Math.min(PIECE, dst.remaining()));
            int n;
            try {
                n = this.file.read(dst, at + total);
            } finally {
                dst.limit(limit);
            }
            if (n <= 0) {
                return total > 0 ? total : n;
            }
            total += n;
        }
        return total;
    }

    @Override
    public int read(ByteBuffer dst, long at) throws IOException {
        if (at < 0) {
            throw new IllegalArgumentException("Negative position");
        }
        this.ensureOpen();
        if (at >= this.size) {
            return -1;
        }
        return this.readAt(dst, at);
    }

    @Override
    public int read(ByteBuffer dst) throws IOException {
        this.ensureOpen();
        long[] at = this.position.get();
        if (at[0] >= this.size) {
            return -1;
        }
        int n = this.readAt(dst, at[0]);
        if (n > 0) {
            at[0] += n;
        }
        return n;
    }

    @Override
    public long read(ByteBuffer[] dsts, int offset, int length) throws IOException {
        Objects.checkFromIndexSize(offset, length, dsts.length);
        this.ensureOpen();
        long[] at = this.position.get();
        if (at[0] >= this.size) {
            return -1;
        }
        long total = 0;
        for (int i = offset; i < offset + length; i++) {
            ByteBuffer dst = dsts[i];
            while (dst.hasRemaining()) {
                int n = this.readAt(dst, at[0]);
                if (n <= 0) {
                    return total;
                }
                at[0] += n;
                total += n;
            }
        }
        return total;
    }

    @Override
    public long position() throws IOException {
        this.ensureOpen();
        return this.position.get()[0];
    }

    @Override
    public FileChannel position(long newPosition) throws IOException {
        if (newPosition < 0) {
            throw new IllegalArgumentException("Negative position");
        }
        this.ensureOpen();
        this.position.get()[0] = newPosition;
        return this;
    }

    @Override
    public long size() throws IOException {
        this.ensureOpen();
        return this.size;
    }

    @Override
    public long transferTo(long at, long count, WritableByteChannel target) throws IOException {
        if (at < 0 || count < 0) {
            throw new IllegalArgumentException("Negative position or count");
        }
        this.ensureOpen();
        if (at >= this.size) {
            return 0;
        }
        return this.file.transferTo(at, Math.min(count, this.size - at), target);
    }

    @Override
    public MappedByteBuffer map(MapMode mode, long at, long length) throws IOException {
        this.ensureOpen();
        if (mode != MapMode.READ_ONLY) {
            throw new NonWritableChannelException();
        }
        return this.file.map(MapMode.READ_ONLY, at, length);
    }

    @Override
    public void force(boolean metaData) throws IOException {
        this.ensureOpen();
    }

    @Override
    public int write(ByteBuffer src) {
        throw new NonWritableChannelException();
    }

    @Override
    public long write(ByteBuffer[] srcs, int offset, int length) {
        throw new NonWritableChannelException();
    }

    @Override
    public int write(ByteBuffer src, long at) {
        throw new NonWritableChannelException();
    }

    @Override
    public FileChannel truncate(long newSize) {
        throw new NonWritableChannelException();
    }

    @Override
    public long transferFrom(ReadableByteChannel src, long at, long count) {
        throw new NonWritableChannelException();
    }

    @Override
    public FileLock lock(long at, long length, boolean shared) throws IOException {
        return this.tryLock(at, length, shared);
    }

    @Override
    public FileLock tryLock(long at, long length, boolean shared) throws IOException {
        if (!shared) {
            throw new NonWritableChannelException();
        }
        throw new IOException("Nested jars that Silicium keeps on disk cannot be locked");
    }

    @Override
    protected void implCloseChannel() {
        // The shared channel stays open for the other views; it is closed (and the file deleted) when the game exits
    }
}
