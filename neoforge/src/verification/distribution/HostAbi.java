import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.constantpool.ClassEntry;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.jar.JarFile;
import static java.lang.reflect.Modifier.*;

/** Compare class files without loading Minecraft, running static initializers or linking optional mods. JDK 25. */
public final class HostAbi {
    private record Entry(int access, Map<String, Integer> members, String parent, Set<String> interfaces) {}
    private static Map<String, Entry> scan(String file) throws IOException {
        var types = new TreeMap<String, Entry>();
        try (var jar = new JarFile(Path.of(file).toFile())) {
            for (var item : jar.stream().filter(e -> e.getName().endsWith(".class")).toList()) {
                ClassModel type;
                try (var in = jar.getInputStream(item)) {
                    type = ClassFile.of().parse(in.readAllBytes());
                }
                var members = new LinkedHashMap<String, Integer>();
                type.fields().forEach(f -> members.put(f.fieldName().stringValue() + ":" + f.fieldType().stringValue(),
                        f.flags().flagsMask()));
                type.methods().forEach(m -> members.put(m.methodName().stringValue() + m.methodType().stringValue(),
                        m.flags().flagsMask()));
                var name = type.thisClass().asInternalName();
                var faces = type.interfaces().stream().map(ClassEntry::asInternalName).collect(java.util.stream.Collectors.toSet());
                if (types.put(name, new Entry(type.flags().flagsMask(), members,
                        type.superclass().map(ClassEntry::asInternalName).orElse(""), faces)) != null)
                    throw new IllegalArgumentException("Duplicate class " + name);
            }
        }
        return types;
    }

    private static boolean visible(int flags) {
        return isPublic(flags) || isProtected(flags);
    }

    private static boolean compatible(int before, int after) {
        return visible(after) && (!isPublic(before) || isPublic(after)) && isStatic(before) == isStatic(after)
                && (isFinal(before) || !isFinal(after)) && (isAbstract(before) || !isAbstract(after));
    }

    private static int member(Map<String, Entry> types, Entry type, String id) {
        while (type != null) {
            if (type.members.containsKey(id)) return type.members.get(id);
            if (id.startsWith("<init>(")) break;
            type = types.get(type.parent);
        }
        return 0;
    }

    public static void main(String[] args) throws IOException {
        if (args.length < 2 || args.length > 3) throw new IllegalArgumentException("HostAbi.java upstream.jar candidate.jar [package/prefix/]");
        var old = scan(args[0]);
        var next = scan(args[1]);
        int classes = 0, members = 0, gaps = 0;
        for (var entry : old.entrySet()) {
            var name = entry.getKey();
            if (args.length == 3 && !name.startsWith(args[2])) continue;
            var type = entry.getValue();
            if (!visible(type.access)) continue;
            classes++;
            var candidate = next.get(name);
            if (candidate == null || !compatible(type.access, candidate.access)
                    || isInterface(type.access) != isInterface(candidate.access)
                    || !candidate.interfaces.containsAll(type.interfaces)
                    || !type.parent.equals("java/lang/Object") && !type.parent.equals(candidate.parent)) {
                System.err.println("Changed class " + name);
                gaps++;
                continue;
            }
            for (var required : type.members.entrySet()) {
                if (!visible(required.getValue())) continue;
                members++;
                if (!compatible(required.getValue(), member(next, candidate, required.getKey()))) {
                    System.err.println("Changed member " + name + "#" + required.getKey());
                    gaps++;
                }
            }
            if (isInterface(type.access)) {
                for (var added : candidate.members.entrySet()) {
                    if (isAbstract(added.getValue()) && !type.members.containsKey(added.getKey())) {
                        System.err.println("New mandatory method " + name + "#" + added.getKey());
                        gaps++;
                    }
                }
            }
        }
        if (classes == 0 || members == 0 || gaps > 0) throw new AssertionError("classes=" + classes + " members=" + members + " gaps=" + gaps);
        System.out.println("HOST_ABI_PASS classes=" + classes + " members=" + members);
    }
}
