package dev.denismasterherobrine.silicium.analysis;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

final class ClassFileScanner {
    private static final String MIXIN_DESCRIPTOR = "Lorg/spongepowered/asm/mixin/Mixin;";
    private static final byte[] MIXIN_TOKEN = MIXIN_DESCRIPTOR.getBytes(StandardCharsets.UTF_8);
    private static final String CODEC_DESCRIPTOR = "Lcom/mojang/serialization/Codec;";
    private static final String MAP_CODEC_DESCRIPTOR = "Lcom/mojang/serialization/MapCodec;";
    private static final byte[] CODEC_TOKEN = CODEC_DESCRIPTOR.getBytes(StandardCharsets.UTF_8);
    private static final byte[] MAP_CODEC_TOKEN = MAP_CODEC_DESCRIPTOR.getBytes(StandardCharsets.UTF_8);

    private static final int TAG_UTF8 = 1;
    private static final int TAG_CLASS = 7;
    private static final int TAG_STRING = 8;
    private static final int TAG_FIELDREF = 9;
    private static final int TAG_METHODREF = 10;
    private static final int TAG_INTERFACE_METHODREF = 11;

    record Result(List<ScanHit> hits, MixinDecl mixin) {
    }

    private ClassFileScanner() {
    }

    static Result scan(byte[] bytes, String modId) {
        boolean probeCandidate = false;
        for (byte[] token : CompatProbes.quickTokens()) {
            if (indexOf(bytes, token) >= 0) {
                probeCandidate = true;
                break;
            }
        }
        boolean mixinCandidate = indexOf(bytes, MIXIN_TOKEN) >= 0;
        boolean codecCandidate = indexOf(bytes, CODEC_TOKEN) >= 0 || indexOf(bytes, MAP_CODEC_TOKEN) >= 0;
        if (!probeCandidate && !mixinCandidate && !codecCandidate) {
            return null;
        }

        ConstantPool pool = ConstantPool.parse(bytes);
        if (pool == null) {
            return null;
        }
        String className = pool.className();

        MixinDecl mixin = null;
        Set<String> mixinTargets = Set.of();
        if (mixinCandidate) {
            List<String> targets = readMixinTargets(bytes);
            if (targets != null) {
                mixin = new MixinDecl(modId, className, List.copyOf(new LinkedHashSet<>(targets)));
                mixinTargets = new HashSet<>(targets);
            }
        }

        List<ScanHit> hits = probeCandidate ? findHits(bytes, pool, modId, className, mixin != null, mixinTargets) : List.of();
        if (codecCandidate && mixin == null) {
            List<ScanHit> codecs = staticCodecs(bytes, modId, className);
            if (!codecs.isEmpty()) {
                hits = new ArrayList<>(hits);
                hits.addAll(codecs);
            }
        }
        if (mixinTargets.contains(CompatProbes.OWO_DERIVED_MAP)) {
            hits = new ArrayList<>(hits);
            hits.add(new ScanHit(CompatProbes.OWO_WRAPPER_MIXIN.id(), modId, className, ScanHit.Kind.MIXIN, OwoWrapperMixins.classify(bytes)));
        }
        if (hits.isEmpty() && mixin == null) {
            return null;
        }
        return new Result(hits, mixin);
    }

    private static List<ScanHit> findHits(byte[] bytes, ConstantPool pool, String modId, String className, boolean isMixin,
                                          Set<String> mixinTargets) {
        Set<ScanHit> hits = new LinkedHashSet<>();

        for (int i = 1; i < pool.count; i++) {
            int tag = pool.tag(i);
            if (tag != TAG_FIELDREF && tag != TAG_METHODREF && tag != TAG_INTERFACE_METHODREF) {
                continue;
            }
            String owner = pool.className(pool.u2(i, 1));
            if (owner == null || !CompatProbes.owners().contains(owner)) {
                continue;
            }
            String name = pool.utf8(pool.u2(pool.u2(i, 3), 1));
            for (Probe probe : CompatProbes.probesFor(owner)) {
                boolean kindMatches = probe.kind() == Probe.Kind.FIELD ? tag == TAG_FIELDREF : tag != TAG_FIELDREF;
                if (!kindMatches || !probe.member().equals(name)) {
                    continue;
                }
                if (mixinTargets.contains(owner)) {
                    hits.add(new ScanHit(probe.id(), modId, className, ScanHit.Kind.MIXIN, ""));
                } else if (CompatProbes.STATIC_MAPS.containsKey(probe)) {
                    Set<String> assigning = className.equals(owner) ? CompatProbes.STATIC_MAPS.get(probe) : Set.of();
                    hits.add(new ScanHit(probe.id(), modId, className, ScanHit.Kind.DIRECT, MapLookups.classifyStatic(bytes, owner, name, assigning)));
                } else if (CompatProbes.BAKERY_MAPS.contains(probe)) {
                    String use = MapLookups.classify(bytes, owner, name);
                    hits.add(new ScanHit(probe.id(), modId, className, ScanHit.Kind.DIRECT, !use.isEmpty() ? use : isMixin ? ScanHit.IN_MIXIN : ""));
                } else if (isMixin) {
                    hits.add(new ScanHit(probe.id(), modId, className, ScanHit.Kind.DIRECT, ScanHit.IN_MIXIN));
                } else if (probe == CompatProbes.NATIVE_IMAGE_PIXELS) {
                    hits.add(new ScanHit(probe.id(), modId, className, ScanHit.Kind.DIRECT, PixelReadProvenance.classify(bytes)));
                } else if (probe == CompatProbes.POLYGON_VERTICES) {
                    hits.add(new ScanHit(probe.id(), modId, className, ScanHit.Kind.DIRECT, VertexWrites.classify(bytes)));
                } else {
                    hits.add(new ScanHit(probe.id(), modId, className, ScanHit.Kind.DIRECT, ""));
                }
            }
        }

        String[] utf8 = pool.allUtf8();

        for (String target : mixinTargets) {
            for (Probe probe : CompatProbes.probesFor(target)) {
                if (namesMember(utf8, probe.member())) {
                    hits.add(new ScanHit(probe.id(), modId, className, ScanHit.Kind.MIXIN, ""));
                }
            }
        }

        for (Probe probe : CompatProbes.nameProbes()) {
            if (namesMember(utf8, probe.member())) {
                hits.add(new ScanHit(probe.id(), modId, className, ScanHit.Kind.DIRECT, isMixin ? ScanHit.IN_MIXIN : ""));
            }
        }

        boolean reflective = usesReflection(pool);
        for (int i = 1; reflective && i < pool.count; i++) {
            if (pool.tag(i) != TAG_STRING) {
                continue;
            }
            String value = pool.utf8(pool.u2(i, 1));
            if (value == null) {
                continue;
            }
            for (Probe probe : CompatProbes.ALL) {
                if (!probe.member().equals(value)) {
                    continue;
                }
                for (String owner : probe.owners()) {
                    if (!mixinTargets.contains(owner) && mentions(utf8, owner)) {
                        hits.add(new ScanHit(probe.id(), modId, className, ScanHit.Kind.REFLECTION, isMixin ? ScanHit.IN_MIXIN : ""));
                        break;
                    }
                }
            }
        }
        return new ArrayList<>(hits);
    }

    private static final Set<String> REFLECTIVE_OWNERS = Set.of(
            "java/lang/Class", "java/lang/invoke/MethodHandles$Lookup", "java/lang/invoke/MethodHandles",
            "sun/misc/Unsafe", "jdk/internal/misc/Unsafe", "net/neoforged/fml/util/ObfuscationReflectionHelper",
            "java/lang/reflect/Field", "java/lang/reflect/Method");
    private static final Set<String> REFLECTIVE_METHODS = Set.of(
            "getDeclaredField", "getField", "getDeclaredFields", "getFields", "getDeclaredMethod", "getMethod",
            "getDeclaredMethods", "getMethods", "findField", "findMethod", "findVarHandle", "findGetter", "findSetter",
            "findVirtual", "findStatic", "findSpecial", "unreflect", "unreflectGetter", "unreflectSetter",
            "unreflectVarHandle", "objectFieldOffset", "privateLookupIn");

    private static boolean usesReflection(ConstantPool pool) {
        for (int i = 1; i < pool.count; i++) {
            int tag = pool.tag(i);
            if (tag != TAG_METHODREF && tag != TAG_INTERFACE_METHODREF) {
                continue;
            }
            String owner = pool.className(pool.u2(i, 1));
            if (owner != null && REFLECTIVE_OWNERS.contains(owner)
                    && REFLECTIVE_METHODS.contains(pool.utf8(pool.u2(pool.u2(i, 3), 1)))) {
                return true;
            }
        }
        return false;
    }

    private static boolean namesMember(String[] utf8, String member) {
        String call = member + "(";
        String field = member + ":";
        String qualifiedCall = ";" + member + "(";
        String qualifiedField = ";" + member + ":";
        for (String s : utf8) {
            if (s == null) {
                continue;
            }
            if (s.equals(member) || s.startsWith(call) || s.startsWith(field)
                    || s.contains(qualifiedCall) || s.contains(qualifiedField)) {
                return true;
            }
        }
        return false;
    }

    private static boolean mentions(String[] utf8, String owner) {
        String dotted = owner.replace('/', '.');
        for (String s : utf8) {
            if (s != null && (s.contains(owner) || s.contains(dotted))) {
                return true;
            }
        }
        return false;
    }

    private static List<ScanHit> staticCodecs(byte[] bytes, String modId, String className) {
        List<ScanHit> hits = new ArrayList<>();
        try {
            new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public org.objectweb.asm.FieldVisitor visitField(int access, String name, String descriptor, String signature, Object value) {
                    if ((access & Opcodes.ACC_STATIC) != 0 && (descriptor.equals(CODEC_DESCRIPTOR) || descriptor.equals(MAP_CODEC_DESCRIPTOR))) {
                        hits.add(new ScanHit(CompatProbes.STATIC_CODECS.id(), modId, className, ScanHit.Kind.DIRECT, name + ":" + descriptor));
                    }
                    return null;
                }
            }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        } catch (RuntimeException e) {
            return List.of();
        }
        return hits;
    }

    static List<String> readMixinTargets(byte[] bytes) {
        List<String> targets = new ArrayList<>();
        boolean[] isMixin = new boolean[1];
        try {
            new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
                    if (!MIXIN_DESCRIPTOR.equals(descriptor)) {
                        return null;
                    }
                    isMixin[0] = true;
                    return new AnnotationVisitor(Opcodes.ASM9) {
                        @Override
                        public void visit(String name, Object value) {
                            collect(name, value, targets);
                        }

                        @Override
                        public AnnotationVisitor visitArray(String arrayName) {
                            return new AnnotationVisitor(Opcodes.ASM9) {
                                @Override
                                public void visit(String name, Object value) {
                                    collect(arrayName, value, targets);
                                }
                            };
                        }
                    };
                }
            }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        } catch (RuntimeException e) {
            return null;
        }
        return isMixin[0] ? targets : null;
    }

    private static void collect(String name, Object value, List<String> targets) {
        if ("value".equals(name) && value instanceof Type type) {
            targets.add(type.getInternalName());
        } else if ("targets".equals(name) && value instanceof String target) {
            targets.add(target.replace('.', '/'));
        }
    }

    static int indexOf(byte[] haystack, byte[] needle) {
        int n = needle.length;
        int limit = haystack.length - n;
        if (limit < 0) {
            return -1;
        }
        int last = n - 1;
        byte lastByte = needle[last];
        int[] skip = skipTable(needle);
        int i = 0;
        while (i <= limit) {
            byte b = haystack[i + last];
            if (b == lastByte) {
                int j = last - 1;
                while (j >= 0 && haystack[i + j] == needle[j]) {
                    j--;
                }
                if (j < 0) {
                    return i;
                }
            }
            i += skip[b & 0xFF];
        }
        return -1;
    }

    private static final Map<byte[], int[]> SKIP_TABLES = new ConcurrentHashMap<>();

    private static int[] skipTable(byte[] needle) {
        return SKIP_TABLES.computeIfAbsent(needle, n -> {
            int[] table = new int[256];
            Arrays.fill(table, n.length);
            for (int i = 0; i < n.length - 1; i++) {
                table[n[i] & 0xFF] = n.length - 1 - i;
            }
            return table;
        });
    }

    static final class ConstantPool {
        private final byte[] b;
        private final int[] offsets;
        final int count;
        private final int thisClass;

        private ConstantPool(byte[] b, int[] offsets, int count, int thisClass) {
            this.b = b;
            this.offsets = offsets;
            this.count = count;
            this.thisClass = thisClass;
        }

        static ConstantPool parse(byte[] b) {
            if (b.length < 10 || (b[0] & 0xFF) != 0xCA || (b[1] & 0xFF) != 0xFE || (b[2] & 0xFF) != 0xBA || (b[3] & 0xFF) != 0xBE) {
                return null;
            }
            int count = ((b[8] & 0xFF) << 8) | (b[9] & 0xFF);
            int[] offsets = new int[count];
            int p = 10;
            try {
                for (int i = 1; i < count; i++) {
                    offsets[i] = p;
                    int tag = b[p] & 0xFF;
                    switch (tag) {
                        case 1 -> p += 3 + (((b[p + 1] & 0xFF) << 8) | (b[p + 2] & 0xFF));
                        case 3, 4 -> p += 5;
                        case 5, 6 -> {
                            p += 9;
                            i++;
                        }
                        case 7, 8, 16, 19, 20 -> p += 3;
                        case 9, 10, 11, 12, 17, 18 -> p += 5;
                        case 15 -> p += 4;
                        default -> {
                            return null;
                        }
                    }
                }
                int thisClass = ((b[p + 2] & 0xFF) << 8) | (b[p + 3] & 0xFF);
                return new ConstantPool(b, offsets, count, thisClass);
            } catch (ArrayIndexOutOfBoundsException e) {
                return null;
            }
        }

        int tag(int index) {
            int offset = this.offsets[index];
            return offset == 0 ? 0 : this.b[offset] & 0xFF;
        }

        int u2(int index, int delta) {
            int p = this.offsets[index] + delta;
            return ((this.b[p] & 0xFF) << 8) | (this.b[p + 1] & 0xFF);
        }

        String className() {
            String name = this.className(this.thisClass);
            return name != null ? name : "?";
        }

        String className(int classIndex) {
            if (classIndex <= 0 || classIndex >= this.count || this.tag(classIndex) != TAG_CLASS) {
                return null;
            }
            return this.utf8(this.u2(classIndex, 1));
        }

        String utf8(int index) {
            if (index <= 0 || index >= this.count || this.tag(index) != TAG_UTF8) {
                return null;
            }
            int p = this.offsets[index];
            int length = ((this.b[p + 1] & 0xFF) << 8) | (this.b[p + 2] & 0xFF);
            return decodeModifiedUtf8(this.b, p + 3, length);
        }

        String[] allUtf8() {
            String[] out = new String[this.count];
            for (int i = 1; i < this.count; i++) {
                if (this.tag(i) == TAG_UTF8) {
                    out[i] = this.utf8(i);
                }
            }
            return out;
        }

        private static String decodeModifiedUtf8(byte[] b, int start, int length) {
            int end = start + length;
            boolean ascii = true;
            for (int i = start; i < end; i++) {
                if (b[i] < 0) {
                    ascii = false;
                    break;
                }
            }
            if (ascii) {
                return new String(b, start, length, StandardCharsets.ISO_8859_1);
            }
            char[] chars = new char[length];
            int n = 0;
            int i = start;
            while (i < end) {
                int c = b[i++] & 0xFF;
                if (c < 0x80) {
                    chars[n++] = (char) c;
                } else if ((c & 0xE0) == 0xC0 && i < end) {
                    chars[n++] = (char) (((c & 0x1F) << 6) | (b[i++] & 0x3F));
                } else if ((c & 0xF0) == 0xE0 && i + 1 < end) {
                    chars[n++] = (char) (((c & 0x0F) << 12) | ((b[i++] & 0x3F) << 6) | (b[i++] & 0x3F));
                } else {
                    chars[n++] = '?';
                }
            }
            return new String(chars, 0, n);
        }
    }
}
