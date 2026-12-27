package dev.blizzard.hub;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** As if the power was cut after a number of operations: nothing else is done, not even what tidies up. */
class CutShort extends WorldFiles {
    static final class Cut extends RuntimeException {
        private static final long serialVersionUID = 1;
    }

    private final int operations;
    private final boolean otherDisk;
    private int done;

    /** {@code otherDisk} is as if the shared folder was in another one. */
    CutShort(int operations, boolean otherDisk) {
        this.operations = operations;
        this.otherDisk = otherDisk;
    }

    private void count() {
        if (done >= operations) {
            throw new Cut();
        }
        done++;
    }

    @Override
    void move(Path from, Path to) throws IOException {
        if (otherDisk && from.toString().contains("hub") != to.toString().contains("hub")) {
            throw new AtomicMoveNotSupportedException(from.toString(), to.toString(), "other disk");
        }
        count();
        super.move(from, to);
    }

    @Override
    void write(Path file, String text) throws IOException {
        count();
        super.write(file, text);
    }

    @Override
    void createDirectory(Path folder) throws IOException {
        count();
        super.createDirectory(folder);
    }

    @Override
    byte[] copyFile(Path from, Path to, Copied copied) throws IOException {
        count();
        return super.copyFile(from, to, copied);
    }

    @Override
    void zip(Path world, Path file, Progress progress) throws IOException {
        count();
        super.zip(world, file, progress);
    }

    @Override
    void extractFile(ZipFile zip, ZipEntry entry, Path file, Copied copied) throws IOException {
        count();
        super.extractFile(zip, entry, file, copied);
    }

    @Override
    void deleteFile(Path file) throws IOException {
        count();
        super.deleteFile(file);
    }
}
