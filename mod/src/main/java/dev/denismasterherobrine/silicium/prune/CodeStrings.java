package dev.denismasterherobrine.silicium.prune;

import dev.denismasterherobrine.silicium.platform.LoadedMod;
import dev.denismasterherobrine.silicium.platform.Platform;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class CodeStrings {
    private static final Logger LOGGER = LoggerFactory.getLogger("Silicium");
    private static final int MIN_LENGTH = 4;
    private static final int MAX_LENGTH = 160;
    private static final boolean[] ALLOWED = new boolean[128];
    private static final String[] DATA_GENERATORS = {
            "net/minecraft/data/", "net/neoforged/neoforge/client/model/generators/", "net/neoforged/neoforge/common/data/",
            "net/fabricmc/fabric/api/datagen/", "net/fabricmc/fabric/api/client/datagen/"};

    static {
        for (char c = 'a'; c <= 'z'; c++) {
            ALLOWED[c] = true;
        }
        for (char c = '0'; c <= '9'; c++) {
            ALLOWED[c] = true;
        }
        for (char c : new char[]{'_', '.', '-', '/', ':'}) {
            ALLOWED[c] = true;
        }
    }

    private record Source(String file, Set<String> namespaces) {
    }

    private final Map<String, Source[]> strings = new ConcurrentHashMap<>(1 << 14);

    private CodeStrings() {
    }

    int size() {
        return this.strings.size();
    }

    boolean names(String namespace, String path) {
        return this.namedBy(namespace, path) != null;
    }

    String namedBy(String namespace, String path) {
        return this.namedBy(namespace, path, true);
    }

    String textureNamedBy(String namespace, String path) {
        return this.namedBy(namespace, path, !path.startsWith("entity/") && !path.startsWith("armor/"));
    }

    private String namedBy(String namespace, String path, boolean ends) {
        Source[] exact = this.strings.get(namespace + ':' + path);
        if (exact != null) {
            return exact[0].file();
        }
        String file = this.speakerFor(path, namespace);
        for (int slash = ends ? path.indexOf('/') : -1; file == null && slash >= 0; slash = path.indexOf('/', slash + 1)) {
            if (path.indexOf('/', slash + 1) < 0) {
                break;
            }
            file = this.speakerFor(path.substring(slash + 1), namespace);
        }
        return file;
    }

    private String speakerFor(String name, String namespace) {
        Source[] sources = this.strings.get(name);
        if (sources != null) {
            for (Source source : sources) {
                if (source.namespaces().contains(namespace)) {
                    return source.file();
                }
            }
        }
        return null;
    }

    static CodeStrings collect(Set<String> namespaces) {
        CodeStrings out = new CodeStrings();
        List<LoadedMod> mods = Platform.mods();
        Set<String> known = new HashSet<>(namespaces);
        for (LoadedMod mod : mods) {
            known.addAll(mod.ids());
        }
        mods.parallelStream().forEach(mod -> {
            Scan scan = new Scan(known);
            scan.owned.add("minecraft");
            scan.owned.addAll(mod.ids());
            scan.owned.addAll(mod.required());
            try {
                mod.visit((name, content) -> {
                    if (name.endsWith(".class")) {
                        scan.classFile(content.read());
                    } else {
                        scan.resource(name);
                    }
                });
            } catch (IOException | RuntimeException e) {
                LOGGER.debug("[Silicium] Asset pruning: could not read the code of {}", mod.fileName(), e);
            }
            Source[] source = {new Source(mod.fileName(), Set.copyOf(scan.owned))};
            for (String name : scan.names) {
                out.strings.merge(name, source, CodeStrings::concat);
            }
        });
        return out;
    }

    private static Source[] concat(Source[] first, Source[] second) {
        Source[] both = Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, both, first.length, second.length);
        return both;
    }

    private static final class Scan {
        private final Set<String> knownNamespaces;
        private final Set<String> names = new HashSet<>();
        private final Set<String> owned = new HashSet<>();

        Scan(Set<String> knownNamespaces) {
            this.knownNamespaces = knownNamespaces;
        }

        private void resource(String name) {
            if (name.startsWith("assets/")) {
                int end = name.indexOf('/', "assets/".length());
                if (end > 0) {
                    this.owned.add(name.substring("assets/".length(), end));
                }
            }
        }

        private void classFile(byte[] bytes) {
            if (bytes.length < 10 || u2(bytes, 0) != 0xCAFE || u2(bytes, 2) != 0xBABE) {
                return;
            }
            int count = u2(bytes, 8);
            int[] utf8 = new int[count];
            int[] classNames = new int[count];
            int[] stringRefs = new int[count];
            int refs = 0;
            int pos = 10;
            try {
                for (int index = 1; index < count; index++) {
                    int tag = bytes[pos] & 0xFF;
                    switch (tag) {
                        case 1 -> {
                            utf8[index] = pos;
                            pos += 3 + u2(bytes, pos + 1);
                        }
                        case 3, 4, 9, 10, 11, 12, 17, 18 -> pos += 5;
                        case 5, 6 -> {
                            pos += 9;
                            index++;
                        }
                        case 7 -> {
                            classNames[index] = u2(bytes, pos + 1);
                            pos += 3;
                        }
                        case 8 -> {
                            stringRefs[refs++] = u2(bytes, pos + 1);
                            pos += 3;
                        }
                        case 16, 19, 20 -> pos += 3;
                        case 15 -> pos += 4;
                        default -> {
                            return;
                        }
                    }
                }
                if (generatesData(bytes, utf8[classNames[u2(bytes, pos + 4)]])) {
                    return;
                }
                for (int i = 0; i < refs; i++) {
                    int ref = stringRefs[i];
                    if (ref <= 0 || ref >= count || utf8[ref] == 0) {
                        continue;
                    }
                    int start = utf8[ref] + 3;
                    int length = u2(bytes, utf8[ref] + 1);
                    if (looksLikePath(bytes, start, length)) {
                        String constant = string(bytes, start, length);
                        this.names.add(normalize(constant));
                        int colon = constant.indexOf(':');
                        if (colon > 0) {
                            this.namespace(constant.substring(0, colon));
                        }
                    } else if (length >= 2 && length <= 64) {
                        this.namespace(string(bytes, start, length));
                    }
                }
            } catch (ArrayIndexOutOfBoundsException e) {
                // A truncated or unusual class file: nothing to learn from it
            }
        }

        private void namespace(String constant) {
            if (this.knownNamespaces.contains(constant)) {
                this.owned.add(constant);
            }
        }
    }

    private static boolean generatesData(byte[] bytes, int superName) {
        if (superName == 0) {
            return false;
        }
        String name = string(bytes, superName + 3, u2(bytes, superName + 1));
        for (String prefix : DATA_GENERATORS) {
            if (name.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private static String string(byte[] bytes, int start, int length) {
        return new String(bytes, start, length, StandardCharsets.ISO_8859_1);
    }

    private static boolean looksLikePath(byte[] bytes, int start, int length) {
        if (length < MIN_LENGTH || length > MAX_LENGTH) {
            return false;
        }
        boolean slash = false;
        for (int i = start; i < start + length; i++) {
            int c = bytes[i];
            if (c < 0 || !ALLOWED[c]) {
                return false;
            }
            slash |= c == '/';
        }
        return slash;
    }

    static String normalize(String constant) {
        int colon = constant.indexOf(':');
        String namespace = colon >= 0 ? constant.substring(0, colon + 1) : "";
        String path = constant.substring(colon + 1);
        if (path.startsWith("models/") && path.endsWith(".json")) {
            path = path.substring("models/".length(), path.length() - ".json".length());
        } else {
            return constant;
        }
        return namespace + path;
    }

    private static int u2(byte[] bytes, int pos) {
        return (bytes[pos] & 0xFF) << 8 | (bytes[pos + 1] & 0xFF);
    }
}
