import com.sun.source.tree.*;
import com.sun.source.util.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;
import javax.lang.model.element.*;
import javax.tools.*;

/** Reads the Java sources without running the mod or writing class files. */
class Index {
    record Topic(String group, String title, String tags) {}
    record FileInfo(String name, String path, Topic topic, String source) {}
    record Member(String file, String owner, String name, String signature, String kind, int start, int end,
                  Set<Element> calls) {
        String key() { return owner + "." + name; }
        String id() { return key() + signature; }
    }

    private final Path root, nav;
    private final Map<String, Topic> topics = new LinkedHashMap<>();
    private final List<FileInfo> files = new ArrayList<>();
    private final Map<Element, Member> members = new LinkedHashMap<>();
    private final Map<String, List<String>> routes = new LinkedHashMap<>();

    Index(Path root) throws IOException {
        this.root = root;
        nav = root.resolve("navigation");
        for (String line : lines("topics.txt")) {
            String[] parts = line.split("\\|", -1);
            topics.put(parts[1], new Topic(parts[0], parts[2], parts[3]));
        }
        for (String line : lines("routes.txt")) {
            String[] parts = line.split("\\|", 2);
            routes.put(parts[0], List.of(parts[1].split(" ")));
        }
    }

    List<String> lines(String file) throws IOException {
        return Files.readAllLines(nav.resolve(file)).stream().map(s -> s.replace("\ufeff", "").strip())
                .filter(s -> !s.isEmpty() && !s.startsWith("#")).toList();
    }

    void collect(String classPath) throws IOException {
        var compiler = ToolProvider.getSystemJavaCompiler();
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        try (var manager = compiler.getStandardFileManager(diagnostics, null, java.nio.charset.StandardCharsets.UTF_8);
             var paths = Files.walk(root.resolve("src/main/java"))) {
            var sources = paths.filter(p -> p.toString().endsWith(".java")).sorted().toList();
            var options = List.of("-proc:none", "--release", "17", "-classpath", classPath);
            var task = (JavacTask) compiler.getTask(null, manager, diagnostics, options, null,
                    manager.getJavaFileObjectsFromPaths(sources));
            var units = task.parse();
            task.analyze();
            var errors = diagnostics.getDiagnostics().stream().filter(d -> d.getKind() == Diagnostic.Kind.ERROR).toList();
            if (!errors.isEmpty()) throw new IOException(errors.get(0).toString());
            var trees = Trees.instance(task);
            for (var unit : units) {
                var path = root.relativize(Path.of(unit.getSourceFile().toUri())).toString().replace('\\', '/');
                var name = Path.of(path).getFileName().toString().replace(".java", "");
                var topic = topics.getOrDefault(name, path.contains("/mixin/") ? topics.get("*")
                        : new Topic("Другие файлы", name, ""));
                var source = unit.getSourceFile().getCharContent(true).toString().replace("\r\n", "\n");
                files.add(new FileInfo(name, path, topic, source));
                new Scanner(unit, trees, name).scan(unit, null);
            }
        }
    }

    final class Scanner extends TreePathScanner<Void, Member> {
        final CompilationUnitTree unit;
        final Trees trees;
        final String file;
        String owner = "";

        Scanner(CompilationUnitTree unit, Trees trees, String file) {
            this.unit = unit;
            this.trees = trees;
            this.file = file;
        }

        Member add(Tree node, String name, String signature, String kind) {
            var positions = trees.getSourcePositions();
            long start = positions.getStartPosition(unit, node), end = positions.getEndPosition(unit, node);
            if (start < 0 || end <= start) return null;
            var element = trees.getElement(getCurrentPath());
            if (element == null) return null;
            var map = unit.getLineMap();
            var member = new Member(file, owner, name, signature, kind, (int)map.getLineNumber(start),
                    (int)map.getLineNumber(end - 1), new LinkedHashSet<>());
            members.put(element, member);
            return member;
        }

        @Override public Void visitClass(ClassTree node, Member enclosing) {
            String old = owner;
            String name = node.getSimpleName().toString();
            if (name.isBlank()) return super.visitClass(node, enclosing);
            owner = old.isEmpty() ? name : old + "." + name;
            super.visitClass(node, null);
            owner = old;
            return null;
        }

        @Override public Void visitMethod(MethodTree node, Member enclosing) {
            String name = node.getName().toString();
            boolean constructor = name.equals("<init>");
            if (constructor) name = owner.substring(owner.lastIndexOf('.') + 1);
            String args = node.getParameters().stream().map(v -> v.getType().toString())
                    .collect(Collectors.joining(", ", "(", ")"));
            String kind = constructor ? "Конструктор" : node.getModifiers().getAnnotations().stream()
                    .anyMatch(a -> a.getAnnotationType().toString().endsWith("SubscribeEvent")) ? "Событие" : "Метод";
            return super.visitMethod(node, add(node, name, args, kind));
        }

        @Override public Void visitVariable(VariableTree node, Member enclosing) {
            if (!(getCurrentPath().getParentPath().getLeaf() instanceof ClassTree)) return super.visitVariable(node, enclosing);
            var element = trees.getElement(getCurrentPath());
            if (element == null || !element.getKind().isField()) return super.visitVariable(node, enclosing);
            String kind = element.getKind() == ElementKind.ENUM_CONSTANT ? "Перечисление"
                    : element.getModifiers().containsAll(Set.of(Modifier.STATIC, Modifier.FINAL)) ? "Константа" : "Поле";
            return super.visitVariable(node, add(node, node.getName().toString(), "", kind));
        }

        void reference(Member from) {
            if (from != null) {
                var target = trees.getElement(getCurrentPath());
                if (target != null) from.calls.add(target);
            }
        }

        @Override public Void visitMethodInvocation(MethodInvocationTree node, Member from) {
            reference(from);
            return super.visitMethodInvocation(node, from);
        }
        @Override public Void visitMemberReference(MemberReferenceTree node, Member from) {
            reference(from);
            return super.visitMemberReference(node, from);
        }
        @Override public Void visitNewClass(NewClassTree node, Member from) {
            reference(from);
            return super.visitNewClass(node, from);
        }
    }

    static String quote(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
                .replace("\r", "\\r").replace("\t", "\\t").replace("<", "\\u003c") + "\"";
    }

    static String array(Collection<String> items) {
        return items.stream().map(Index::quote).collect(Collectors.joining(",", "[", "]"));
    }

    void publish() throws IOException {
        String version = Files.readAllLines(root.resolve("src/main/resources/META-INF/mods.toml")).stream()
                .filter(s -> s.startsWith("version=")).findFirst().orElseThrow().split("\"")[1];
        var known = members.values().stream().map(Member::key).collect(Collectors.toSet());
        var missing = routes.values().stream().flatMap(List::stream).filter(key -> !known.contains(key)).toList();
        if (!missing.isEmpty()) System.err.println("Update routes: " + missing);
        var guide = new StringBuilder("# Changed: Lockdown · " + version + "\n\n");
        guide.append("Java: src/main/java/lockdown/ · ресурсы: src/main/resources/assets/lockdown/\n");
        guide.append("Методы: navigation/methods.tsv (имя, файл, начало, конец). Обновление: ./build.ps1 -IndexOnly\n");
        guide.append("Lockdown.java: Games — сервер, Round — комната, Vitals — игрок. Правила в RoundRules.\n\n");
        for (var route : routes.entrySet()) guide.append("- ").append(route.getKey()).append(" → ")
                .append(String.join(" → ", route.getValue())).append('\n');
        guide.append("\nПоиск по назначению классов: rg -i 'тема' navigation/topics.txt\n");
        guide.append("\nMixin: src/main/java/lockdown/mixin/ · список в src/main/resources/lockdown.mixins.json\n");
        var table = new StringBuilder("symbol\tfile\tstart\tend\n");
        var entries = new ArrayList<String>();
        for (var member : members.values()) {
            table.append(member.id()).append('\t').append(member.file).append(".java\t")
                    .append(member.start).append('\t').append(member.end).append('\n');
            var related = member.calls.stream().map(members::get).filter(Objects::nonNull)
                    .map(Member::id).distinct().toList();
            entries.add("[" + array(List.of(member.file, member.owner, member.name, member.signature, member.kind))
                    + "," + member.start + "," + member.end + "," + array(related) + "]");
        }
        var fileData = files.stream().map(f -> array(List.of(f.name, f.path, f.topic.group, f.topic.title,
                f.topic.tags, f.source))).toList();
        var routeData = routes.entrySet().stream().map(r -> "[" + quote(r.getKey()) + "," + array(r.getValue()) + "]").toList();
        String data = "{version:" + quote(version) + ",root:" + quote(root.toString().replace('\\','/'))
                + ",files:[" + String.join(",", fileData) + "],routes:[" + String.join(",", routeData)
                + "],members:[" + String.join(",", entries) + "]}";
        var html = Files.readString(nav.resolve("view.html")).replace("/*APP*/", Files.readString(nav.resolve("app.js"))).replace("/*DATA*/", data);
        Files.writeString(nav.resolve("guide.md"), guide);
        Files.writeString(nav.resolve("methods.tsv"), table);
        Files.writeString(nav.resolve("Lockdown.html"), html);
        System.out.printf("%d files, %d symbols, %d routes%n", files.size(), members.size(), routes.size());
    }

    public static void main(String[] args) throws Exception {
        var index = new Index(Path.of(args[0]).toAbsolutePath().normalize());
        index.collect(args[1]);
        index.publish();
    }
}
