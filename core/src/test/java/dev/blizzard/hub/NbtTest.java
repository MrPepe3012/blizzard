package dev.blizzard.hub;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class NbtTest {
    /** Written by Minecraft 26.3: a server, and another one from Direct Connection. */
    static final byte[] REAL = HexFormat.of().parseHex("0a0000090007736572766572730a0000000201000668696464656e00080002"
            + "6970000b756e6f2e6578616d706c650800046e616d650003556e6f0001000668696464656e010800026970000b646f732e657861"
            + "6d706c650800046e616d6500064f63756c746f0000");

    /** A compound with a tag of every type. */
    private static byte[] everything() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeByte(10);
        out.writeUTF("");
        for (int type = 1; type <= 12; type++) {
            out.writeByte(type);
            out.writeUTF("campo ñ " + type);
            value(out, type);
        }
        for (int type = 1; type <= 12; type++) {
            out.writeByte(9);
            out.writeUTF("list " + type);
            out.writeByte(type);
            out.writeInt(2);
            value(out, type);
            value(out, type);
        }
        out.writeByte(0);
        return bytes.toByteArray();
    }

    private static void value(DataOutputStream out, int type) throws IOException {
        switch (type) {
            case 1 -> out.writeByte(-3);
            case 2 -> out.writeShort(-300);
            case 3 -> out.writeInt(70000);
            case 4 -> out.writeLong(Long.MIN_VALUE);
            case 5 -> out.writeFloat(1.5f);
            case 6 -> out.writeDouble(-2.25);
            case 7 -> {
                out.writeInt(3);
                out.write(new byte[] {1, 2, 3});
            }
            case 8 -> out.writeUTF("texto \0 ñ 😀");
            case 9 -> {
                out.writeByte(0);
                out.writeInt(0);
            }
            case 10 -> {
                out.writeByte(1);
                out.writeUTF("x");
                out.writeByte(1);
                out.writeByte(0);
            }
            case 11 -> {
                out.writeInt(2);
                out.writeInt(5);
                out.writeInt(-6);
            }
            default -> {
                out.writeInt(1);
                out.writeLong(7);
            }
        }
    }

    @Test
    void keepsWhatItDoesNotKnow() throws IOException {
        assertArrayEquals(REAL, Nbt.write(Nbt.read(REAL)));
        assertArrayEquals(everything(), Nbt.write(Nbt.read(everything())));
        assertEquals("texto \0 ñ 😀", Nbt.read(everything()).get("campo ñ 8"));
        Nbt.Items servers = (Nbt.Items) Nbt.read(REAL).get("servers");
        assertEquals(Map.of("hidden", (byte) 0, "ip", "uno.example", "name", "Uno"), servers.values().get(0));
    }

    private static byte[] list(int type, int count) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeByte(10);
        out.writeUTF("");
        out.writeByte(9);
        out.writeUTF("a");
        out.writeByte(type);
        out.writeInt(count);
        out.write(new byte[20]);
        return bytes.toByteArray();
    }

    private static byte[] array(int type, int length) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeByte(10);
        out.writeUTF("");
        out.writeByte(type);
        out.writeUTF("a");
        out.writeInt(length);
        out.write(new byte[20]);
        return bytes.toByteArray();
    }

    @Test
    void refusesDamagedFiles() throws IOException {
        for (byte[] whole : List.of(REAL, everything())) {
            for (int length = 0; length < whole.length; length++) {
                byte[] cut = Arrays.copyOf(whole, length);
                assertThrows(IOException.class, () -> Nbt.read(cut), "cut at " + length);
            }
        }
        List<byte[]> damaged = List.of("estropeado".getBytes(StandardCharsets.UTF_8), new byte[100],
                list(1, -1), list(1, Integer.MAX_VALUE), list(0, Integer.MAX_VALUE), list(10, Integer.MAX_VALUE),
                list(13, 1), array(7, -1), array(7, Integer.MAX_VALUE), array(11, Integer.MAX_VALUE),
                array(12, 1 << 29), array(12, -1));
        for (int i = 0; i < damaged.size(); i++) {
            byte[] content = damaged.get(i);
            assertThrows(IOException.class, () -> Nbt.read(content), "damaged " + i);
        }

        ByteArrayOutputStream deep = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(deep);
        for (int i = 0; i < 100_000; i++) {
            out.writeByte(10);
            out.writeUTF("");
        }
        out.write(new byte[100_000]);
        assertThrows(IOException.class, () -> Nbt.read(deep.toByteArray()));
    }
}
