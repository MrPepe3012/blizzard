package dev.blizzard.hub;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The format of the data files of Minecraft, without compression. A compound is a map in its order, a list is
 * {@link Items}, and the rest are the types of Java that they look like.
 */
final class Nbt {
    /** A list, whose items have all the same type. */
    record Items(byte type, List<Object> values) {
    }

    static final int END = 0;
    private static final int BYTE = 1;
    private static final int SHORT = 2;
    static final int INT = 3;
    static final int LONG = 4;
    private static final int FLOAT = 5;
    private static final int DOUBLE = 6;
    private static final int BYTES = 7;
    static final int STRING = 8;
    private static final int LIST = 9;
    static final byte COMPOUND = 10;
    private static final int INTS = 11;
    private static final int LONGS = 12;
    /** The same as the game. */
    private static final int MAX_DEPTH = 512;

    private Nbt() {
    }

    static Map<String, Object> read(byte[] content) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(content));
        if (in.readByte() != COMPOUND) {
            throw new IOException("Not a data file of Minecraft");
        }
        in.readUTF();
        return readCompound(in, 1);
    }

    private static Map<String, Object> readCompound(DataInputStream in, int depth) throws IOException {
        Map<String, Object> compound = new LinkedHashMap<>();
        for (byte type = in.readByte(); type != END; type = in.readByte()) {
            compound.put(in.readUTF(), readValue(in, type, depth));
        }
        return compound;
    }

    private static Object readValue(DataInputStream in, int type, int depth) throws IOException {
        if (depth > MAX_DEPTH) {
            throw new IOException("Damaged file: too many levels");
        }
        return switch (type) {
            case BYTE -> in.readByte();
            case SHORT -> in.readShort();
            case INT -> in.readInt();
            case LONG -> in.readLong();
            case FLOAT -> in.readFloat();
            case DOUBLE -> in.readDouble();
            case BYTES -> {
                byte[] bytes = new byte[length(in, 1)];
                in.readFully(bytes);
                yield bytes;
            }
            case STRING -> in.readUTF();
            case LIST -> {
                byte items = in.readByte();
                int count = length(in, items == END ? Integer.MAX_VALUE : 1);
                List<Object> values = new ArrayList<>();
                for (int i = 0; i < count; i++) {
                    values.add(readValue(in, items, depth + 1));
                }
                yield new Items(items, values);
            }
            case COMPOUND -> readCompound(in, depth + 1);
            case INTS -> {
                int[] ints = new int[length(in, Integer.BYTES)];
                for (int i = 0; i < ints.length; i++) {
                    ints[i] = in.readInt();
                }
                yield ints;
            }
            case LONGS -> {
                long[] longs = new long[length(in, Long.BYTES)];
                for (int i = 0; i < longs.length; i++) {
                    longs[i] = in.readLong();
                }
                yield longs;
            }
            default -> throw new IOException("Damaged file: unknown type " + type);
        };
    }

    /** Passes over a value of a stream without keeping it. */
    static void skip(DataInputStream in, int type) throws IOException {
        skip(in, type, 1);
    }

    private static void skip(DataInputStream in, int type, int depth) throws IOException {
        if (depth > MAX_DEPTH) {
            throw new IOException("Damaged file: too many levels");
        }
        switch (type) {
            case BYTE, SHORT, INT, FLOAT, LONG, DOUBLE -> skipBytes(in, size(type));
            case BYTES -> skipBytes(in, in.readInt());
            case STRING -> skipBytes(in, in.readUnsignedShort());
            case LIST -> {
                byte items = in.readByte();
                int count = in.readInt();
                if (items <= DOUBLE) {
                    skipBytes(in, (long) count * size(items));
                    return;
                }
                for (int i = 0; i < count; i++) {
                    skip(in, items, depth + 1);
                }
            }
            case COMPOUND -> {
                for (byte item = in.readByte(); item != END; item = in.readByte()) {
                    skip(in, STRING, depth);
                    skip(in, item, depth + 1);
                }
            }
            case INTS -> skipBytes(in, (long) in.readInt() * Integer.BYTES);
            case LONGS -> skipBytes(in, (long) in.readInt() * Long.BYTES);
            default -> throw new IOException("Damaged file: unknown type " + type);
        }
    }

    /** That of a number. */
    private static int size(int type) {
        return switch (type) {
            case BYTE -> 1;
            case SHORT -> Short.BYTES;
            case INT, FLOAT -> Integer.BYTES;
            case LONG, DOUBLE -> Long.BYTES;
            default -> 0;
        };
    }

    private static void skipBytes(DataInputStream in, long count) throws IOException {
        if (count < 0) {
            throw new IOException("Damaged file: length " + count);
        }
        in.skipNBytes(count);
    }

    /** Checks it before reserving memory for it. */
    private static int length(DataInputStream in, int size) throws IOException {
        int length = in.readInt();
        if (length < 0 || (long) length * size > in.available()) {
            throw new IOException("Damaged file: length " + length);
        }
        return length;
    }

    static byte[] write(Map<String, Object> root) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeByte(COMPOUND);
        out.writeUTF("");
        writeValue(out, root);
        return bytes.toByteArray();
    }

    private static int type(Object value) {
        if (value instanceof Byte) {
            return BYTE;
        } else if (value instanceof Short) {
            return SHORT;
        } else if (value instanceof Integer) {
            return INT;
        } else if (value instanceof Long) {
            return LONG;
        } else if (value instanceof Float) {
            return FLOAT;
        } else if (value instanceof Double) {
            return DOUBLE;
        } else if (value instanceof byte[]) {
            return BYTES;
        } else if (value instanceof String) {
            return STRING;
        } else if (value instanceof Items) {
            return LIST;
        } else if (value instanceof Map) {
            return COMPOUND;
        } else if (value instanceof int[]) {
            return INTS;
        } else if (value instanceof long[]) {
            return LONGS;
        }
        throw new IllegalArgumentException("Not for a data file: " + value);
    }

    private static void writeValue(DataOutputStream out, Object value) throws IOException {
        switch (type(value)) {
            case BYTE -> out.writeByte((Byte) value);
            case SHORT -> out.writeShort((Short) value);
            case INT -> out.writeInt((Integer) value);
            case LONG -> out.writeLong((Long) value);
            case FLOAT -> out.writeFloat((Float) value);
            case DOUBLE -> out.writeDouble((Double) value);
            case BYTES -> {
                out.writeInt(((byte[]) value).length);
                out.write((byte[]) value);
            }
            case STRING -> out.writeUTF((String) value);
            case LIST -> {
                Items items = (Items) value;
                out.writeByte(items.type());
                out.writeInt(items.values().size());
                for (Object item : items.values()) {
                    writeValue(out, item);
                }
            }
            case COMPOUND -> {
                for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                    out.writeByte(type(entry.getValue()));
                    out.writeUTF((String) entry.getKey());
                    writeValue(out, entry.getValue());
                }
                out.writeByte(END);
            }
            case INTS -> {
                out.writeInt(((int[]) value).length);
                for (int item : (int[]) value) {
                    out.writeInt(item);
                }
            }
            default -> {
                out.writeInt(((long[]) value).length);
                for (long item : (long[]) value) {
                    out.writeLong(item);
                }
            }
        }
    }
}
