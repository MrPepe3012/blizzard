package dev.blizzard.hub;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPInputStream;

/**
 * What a world says about itself.
 *
 * @param lastPlayed  in milliseconds, or 0
 * @param dataVersion that of the Minecraft that saved it, or 0 if it is older than 1.9
 * @param version     the name of that Minecraft, or empty
 */
public record WorldInfo(String name, long lastPlayed, int dataVersion, String version) {
    /** Without compression. A real one takes some kilobytes. */
    private static final long MAX_SIZE = 1 << 26;

    /** Fails if it is damaged. As the game does, it also tries the previous file. */
    public static WorldInfo read(Path world) throws IOException {
        try {
            return readFile(world, "level.dat");
        } catch (IOException e) {
            try {
                return readFile(world, "level.dat_old");
            } catch (IOException old) {
                throw e;
            }
        }
    }

    private static WorldInfo readFile(Path world, String file) throws IOException {
        // The file on its own, as the rest fails at once if it is damaged, and nobody would close it.
        try (InputStream content = Files.newInputStream(world.resolve(file));
                DataInputStream in = new DataInputStream(new BufferedInputStream(new Limited(
                        new GZIPInputStream(content))))) {
            if (in.readByte() != Nbt.COMPOUND) {
                throw new IOException("Not a world: " + world);
            }
            in.readUTF();
            for (byte type = in.readByte(); type != Nbt.END; type = in.readByte()) {
                if (in.readUTF().equals("Data") && type == Nbt.COMPOUND) {
                    return readData(world, in);
                }
                Nbt.skip(in, type);
            }
            throw new IOException("Not a world: " + world);
        }
    }

    /** Only keeps what it needs, as the rest can be very large. */
    private static WorldInfo readData(Path world, DataInputStream in) throws IOException {
        String name = "";
        long lastPlayed = 0;
        int dataVersion = 0;
        String version = "";
        for (byte type = in.readByte(); type != Nbt.END; type = in.readByte()) {
            String tag = in.readUTF();
            if (tag.equals("LevelName") && type == Nbt.STRING) {
                name = in.readUTF();
            } else if (tag.equals("LastPlayed") && type == Nbt.LONG) {
                lastPlayed = in.readLong();
            } else if (tag.equals("DataVersion") && type == Nbt.INT) {
                dataVersion = in.readInt();
            } else if (tag.equals("Version") && type == Nbt.COMPOUND) {
                for (byte inner = in.readByte(); inner != Nbt.END; inner = in.readByte()) {
                    if (in.readUTF().equals("Name") && inner == Nbt.STRING) {
                        version = in.readUTF();
                    } else {
                        Nbt.skip(in, inner);
                    }
                }
            } else {
                Nbt.skip(in, type);
            }
        }
        return new WorldInfo(name.isBlank() ? world.getFileName().toString() : name, lastPlayed, dataVersion, version);
    }

    /** A small file can become a huge one. */
    private static final class Limited extends FilterInputStream {
        private long left = MAX_SIZE;

        private Limited(InputStream in) {
            super(in);
        }

        @Override
        public int read() throws IOException {
            int value = super.read();
            count(value < 0 ? 0 : 1);
            return value;
        }

        @Override
        public int read(byte[] bytes, int offset, int length) throws IOException {
            int read = super.read(bytes, offset, length);
            count(Math.max(read, 0));
            return read;
        }

        @Override
        public long skip(long bytes) throws IOException {
            long skipped = super.skip(bytes);
            count(skipped);
            return skipped;
        }

        private void count(long bytes) throws IOException {
            left -= bytes;
            if (left < 0) {
                throw new IOException("Damaged file: too large");
            }
        }
    }
}
