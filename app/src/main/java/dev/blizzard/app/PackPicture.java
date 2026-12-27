package dev.blizzard.app;

import dev.blizzard.hub.Pack;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** The picture inside a resource pack. */
public final class PackPicture {
    /** Usual ones have 64 or 128 pixels. Others could fill the memory. */
    private static final int MAX_SIDE = 2048;
    private static final int MAX_LENGTH = 8 << 20;
    private static final long PNG = 0x89504E470D0A1A0AL;
    private static final int SIDES = 16;

    private PackPicture() {
    }

    /** Fails if it has none, or if it cannot be used. */
    public static InputStream open(Pack pack) throws IOException {
        // It is closed at once, as nobody can move a file that is open on Windows.
        try (ZipFile zip = new ZipFile(pack.file().toFile())) {
            ZipEntry entry = zip.getEntry("pack.png");
            if (entry == null) {
                throw new IOException("Without a picture: " + pack.name());
            }
            byte[] content;
            try (InputStream picture = zip.getInputStream(entry)) {
                content = picture.readNBytes(MAX_LENGTH + 1);
            }
            ByteBuffer header = ByteBuffer.wrap(content);
            if (content.length > MAX_LENGTH || content.length < SIDES + 2 * Integer.BYTES || header.getLong() != PNG
                    || !isUsual(header.getInt(SIDES)) || !isUsual(header.getInt(SIDES + Integer.BYTES))) {
                throw new IOException("Not a usual picture: " + pack.name());
            }
            return new ByteArrayInputStream(content);
        }
    }

    private static boolean isUsual(int side) {
        return side > 0 && side <= MAX_SIDE;
    }
}
