import xyz.cursedman.filecrypto.cryptors.Cryptor;
import xyz.cursedman.filecrypto.cryptors.CryptorAlgorithm;
import xyz.cursedman.filecrypto.cryptors.CryptorKey;
import xyz.cursedman.filecrypto.cryptors.wrappers.HeaderCryptor;
import xyz.cursedman.filecrypto.keys.AsymmetricKeyCreator;
import xyz.cursedman.filecrypto.keys.KeyCreator;
import xyz.cursedman.filecrypto.keys.KeyInputField;
import xyz.cursedman.filecrypto.keys.KeyInputType;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class ReportData {

    private static final Path CLASSES = Path.of("../target/classes");
    private static final Path GEN = Path.of("gen");
    private static final String APP_PACKAGE = "xyz.cursedman.filecrypto";
    private static final List<String> CONSTANT_PACKAGES = List.of("cryptors", "keys", "benchmark");
    private static final List<Class<?>> DIAGRAM_ROOTS = List.of(Cryptor.class, CryptorKey.class, KeyCreator.class);
    private static final HexFormat HEX = HexFormat.ofDelimiter(" ").withUpperCase();

    public static void main(String[] args) throws Exception {
        List<Class<?>> classes = appClasses();
        Files.createDirectories(GEN);
        write("algorithms.csv", algorithms());
        write("header.csv", header());
        write("constants.csv", constants(classes));
        for (Class<?> root : DIAGRAM_ROOTS) {
            Files.writeString(GEN.resolve("classes-" + root.getSimpleName() + ".dot"), classDiagram(classes, root));
        }
    }

    private static List<List<String>> algorithms() throws IOException {
        List<List<String>> rows = new ArrayList<>(List.of(List.of(
            "name", "asymmetric", "key_sizes", "key_default", "header_bytes", "header_hex"
        )));

        for (CryptorAlgorithm algorithm : CryptorAlgorithm.values()) {
            KeyCreator keyCreator = CryptorAlgorithm.getKeyCreator(algorithm);
            List<KeyInputField> sizeFields = Stream.concat(
                keyCreator.getKeyInputFields().stream(),
                keyCreator.getKeyGeneratorFields().stream()
            ).filter(field -> field.getType() == KeyInputType.SELECTION).toList();
            byte[] header = header(algorithm);

            rows.add(List.of(
                algorithm.getName(),
                String.valueOf(keyCreator instanceof AsymmetricKeyCreator),
                sizeFields.stream().map(field -> String.join("/", field.getOptions())).collect(Collectors.joining(", ")),
                sizeFields.stream().map(KeyInputField::getDefaultValue).collect(Collectors.joining(", ")),
                String.valueOf(header.length),
                HEX.formatHex(header)
            ));
        }

        return rows;
    }

    private static List<List<String>> header() throws IOException {
        CryptorAlgorithm algorithm = CryptorAlgorithm.values()[0];
        int nameBytes = algorithm.getName().getBytes(StandardCharsets.UTF_8).length;
        int lengthFieldBytes = header(algorithm).length - HeaderCryptor.MAGIC_BYTES.length - nameBytes;

        return List.of(
            List.of("magic", "magic_bytes", "length_field_bytes", "max_name_bytes"),
            List.of(
                HeaderCryptor.MAGIC_STRING,
                String.valueOf(HeaderCryptor.MAGIC_BYTES.length),
                String.valueOf(lengthFieldBytes),
                String.valueOf(CryptorAlgorithm.MAX_ALGORITHM_NAME_LENGTH)
            )
        );
    }

    private static byte[] header(CryptorAlgorithm algorithm) throws IOException {
        Cryptor cryptor = defaultCryptor(algorithm);
        byte[] withHeader = encrypt(new HeaderCryptor(cryptor), new byte[0]);
        String name = HeaderCryptor.readHeader(new ByteArrayInputStream(withHeader)).algorithmName();

        if (!name.equals(algorithm.getName())) {
            throw new IllegalStateException(algorithm + " header reads back as " + name);
        }

        return Arrays.copyOf(withHeader, withHeader.length - encrypt(cryptor, new byte[0]).length);
    }

    private static List<List<String>> constants(List<Class<?>> classes) throws IllegalAccessException {
        List<String> names = new ArrayList<>();
        List<String> values = new ArrayList<>();

        for (Class<?> type : classes) {
            if (CONSTANT_PACKAGES.stream().noneMatch(name -> type.getPackageName().startsWith(APP_PACKAGE + "." + name))) {
                continue;
            }
            for (Field field : type.getDeclaredFields()) {
                int modifiers = field.getModifiers();
                if (field.isSynthetic() || !Modifier.isStatic(modifiers) || !Modifier.isFinal(modifiers)) {
                    continue;
                }
                field.setAccessible(true);
                Object value = field.get(null);
                if (value instanceof Number || value instanceof String) {
                    names.add(type.getSimpleName() + "." + field.getName());
                    values.add(String.valueOf(value));
                }
            }
        }

        return List.of(names, values);
    }

    private static String classDiagram(List<Class<?>> classes, Class<?> root) {
        List<Class<?>> members = classes.stream().filter(root::isAssignableFrom).toList();
        Set<Class<?>> nodes = new LinkedHashSet<>(members);
        List<String> edges = new ArrayList<>();

        for (Class<?> type : members) {
            if (members.contains(type.getSuperclass())) {
                edges.add(edge(type, type.getSuperclass(), "arrowhead=empty"));
            }
            for (Class<?> implemented : type.getInterfaces()) {
                if (members.contains(implemented)) {
                    edges.add(edge(type, implemented, "arrowhead=empty, style=dashed"));
                }
            }
            for (Field field : type.getDeclaredFields()) {
                Class<?> fieldType = field.getType();
                if (!Modifier.isStatic(field.getModifiers()) && classes.contains(fieldType) && !fieldType.isEnum()) {
                    nodes.add(fieldType);
                    edges.add(edge(type, fieldType, "arrowhead=vee, arrowtail=diamond, dir=both, label=\" " + field.getName() + "\""));
                }
            }
        }

        StringBuilder dot = new StringBuilder("digraph {\n  rankdir=BT;\n  node [shape=box, fontsize=11];\n  edge [fontsize=9];\n");
        for (Class<?> type : nodes) {
            dot.append("  \"").append(type.getSimpleName()).append("\" [label=\"").append(label(type)).append("\"];\n");
        }
        for (String edge : edges) {
            dot.append("  ").append(edge).append(";\n");
        }
        return dot.append("}\n").toString();
    }

    private static String edge(Class<?> from, Class<?> to, String attributes) {
        return "\"" + from.getSimpleName() + "\" -> \"" + to.getSimpleName() + "\" [" + attributes + "]";
    }

    private static String label(Class<?> type) {
        if (type.isInterface()) {
            return "«interface»\\n" + type.getSimpleName();
        }
        if (Modifier.isAbstract(type.getModifiers())) {
            return "«abstract»\\n" + type.getSimpleName();
        }
        return type.getSimpleName();
    }

    private static Cryptor defaultCryptor(CryptorAlgorithm algorithm) {
        KeyCreator keyCreator = CryptorAlgorithm.getKeyCreator(algorithm);
        Map<String, String> defaults = keyCreator.getKeyGeneratorFields().stream()
            .collect(Collectors.toMap(KeyInputField::getId, KeyInputField::getDefaultValue));
        return keyCreator.createCryptor(keyCreator.generateCryptorKey(defaults));
    }

    private static byte[] encrypt(Cryptor cryptor, byte[] data) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        cryptor.encrypt(new ByteArrayInputStream(data), out);
        return out.toByteArray();
    }

    private static List<Class<?>> appClasses() throws IOException, ClassNotFoundException {
        List<Class<?>> classes = new ArrayList<>();

        try (Stream<Path> paths = Files.walk(CLASSES)) {
            for (Path path : paths.filter(p -> p.toString().endsWith(".class")).sorted().toList()) {
                String file = CLASSES.relativize(path).toString();
                if (file.equals("module-info.class")) {
                    continue;
                }
                String className = file.substring(0, file.length() - ".class".length()).replace(File.separatorChar, '.');
                Class<?> type = Class.forName(className, false, ReportData.class.getClassLoader());
                if (!type.isAnonymousClass() && !type.isLocalClass() && !type.isSynthetic() && !isLombokBuilder(type)) {
                    classes.add(type);
                }
            }
        }

        return classes;
    }

    private static boolean isLombokBuilder(Class<?> type) {
        Class<?> enclosing = type.getEnclosingClass();
        return enclosing != null && type.getSimpleName().startsWith(enclosing.getSimpleName() + "Builder");
    }

    private static void write(String file, List<List<String>> rows) throws IOException {
        Files.write(GEN.resolve(file), rows.stream()
            .map(row -> row.stream().map(ReportData::csvValue).collect(Collectors.joining(",")))
            .toList());
    }

    private static String csvValue(String value) {
        return value.contains(",") || value.contains("\"") ? "\"" + value.replace("\"", "\"\"") + "\"" : value;
    }
}
