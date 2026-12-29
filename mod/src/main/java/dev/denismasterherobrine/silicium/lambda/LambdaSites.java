package dev.denismasterherobrine.silicium.lambda;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

// Gives a finished class Silicium's lambda bootstrap by changing its constant pool only. Uses nothing but the JDK: it runs while classes load.
final class LambdaSites {
    private static final byte[] JDK_OWNER = ascii("java/lang/invoke/LambdaMetafactory");
    private static final byte[] NAME = ascii("metafactory");
    private static final byte[] DESCRIPTOR = ascii("(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodType;"
            + "Ljava/lang/invoke/MethodHandle;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/CallSite;");
    private static final byte[] OWN_OWNER = ascii(LambdaSites.class.getName().replace('.', '/').replace("LambdaSites", "LazyLambdas"));
    private static final int INVOKE_STATIC = 6;

    private LambdaSites() {
    }

    // Null if the class creates no lambda or is not understood.
    static byte[] redirect(byte[] bytes) {
        if (bytes == null || bytes.length < 10 || u4(bytes, 0) != 0xCAFEBABE) {
            return null;
        }
        int count = u2(bytes, 8);
        int[] at = new int[count];
        int owner = 0;
        int pos = 10;
        for (int i = 1; i < count; i++) {
            at[i] = pos;
            switch (bytes[pos]) {
                case 1 -> {
                    int length = u2(bytes, pos + 1);
                    if (length == JDK_OWNER.length && text(bytes, pos, JDK_OWNER)) {
                        owner = i;
                    }
                    pos += 3 + length;
                }
                case 3, 4, 9, 10, 11, 12, 17, 18 -> pos += 5;
                case 5, 6 -> {
                    pos += 9;
                    i++; // takes two entries
                }
                case 7, 8, 16, 19, 20 -> pos += 3;
                case 15 -> pos += 4;
                default -> {
                    return null;
                }
            }
        }
        if (owner == 0 || count + 3 > 0xFFFF) {
            return null;
        }
        // The handles the lambda call sites name as their bootstrap: a static method, metafactory, of the JDK's class.
        byte[] out = null;
        int nameAndType = 0;
        for (int i = 1; i < count; i++) {
            int handle = at[i];
            if (handle == 0 || bytes[handle] != 15 || bytes[handle + 1] != INVOKE_STATIC) {
                continue;
            }
            int method = at[u2(bytes, handle + 2)];
            if (bytes[method] != 10 || u2(bytes, at[u2(bytes, method + 1)] + 1) != owner) {
                continue;
            }
            int signature = u2(bytes, method + 3);
            if (!text(bytes, at[u2(bytes, at[signature] + 1)], NAME) || !text(bytes, at[u2(bytes, at[signature] + 3)], DESCRIPTOR)) {
                continue;
            }
            if (out == null) {
                nameAndType = signature;
                out = grown(bytes, pos, count, nameAndType);
            }
            if (signature == nameAndType) {
                put2(out, handle + 2, count + 2);
            }
        }
        return out;
    }

    // Three entries more at the end of the pool: the name of LazyLambdas, the class, its method.
    private static byte[] grown(byte[] bytes, int end, int count, int nameAndType) {
        int added = 3 + OWN_OWNER.length + 3 + 5;
        byte[] out = new byte[bytes.length + added];
        System.arraycopy(bytes, 0, out, 0, end);
        put2(out, 8, count + 3);
        int pos = end;
        out[pos] = 1;
        put2(out, pos + 1, OWN_OWNER.length);
        System.arraycopy(OWN_OWNER, 0, out, pos + 3, OWN_OWNER.length);
        pos += 3 + OWN_OWNER.length;
        out[pos] = 7;
        put2(out, pos + 1, count);
        out[pos + 3] = 10;
        put2(out, pos + 4, count + 1);
        put2(out, pos + 6, nameAndType);
        System.arraycopy(bytes, end, out, end + added, bytes.length - end);
        return out;
    }

    private static boolean text(byte[] bytes, int entry, byte[] expected) {
        int length = u2(bytes, entry + 1);
        return bytes[entry] == 1 && length == expected.length && Arrays.equals(bytes, entry + 3, entry + 3 + length, expected, 0, length);
    }

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    private static int u2(byte[] bytes, int pos) {
        return (bytes[pos] & 0xFF) << 8 | bytes[pos + 1] & 0xFF;
    }

    private static int u4(byte[] bytes, int pos) {
        return u2(bytes, pos) << 16 | u2(bytes, pos + 2);
    }

    private static void put2(byte[] bytes, int pos, int value) {
        bytes[pos] = (byte) (value >> 8);
        bytes[pos + 1] = (byte) value;
    }
}
