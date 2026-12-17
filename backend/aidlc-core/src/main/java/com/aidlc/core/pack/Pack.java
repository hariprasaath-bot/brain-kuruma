package com.aidlc.core.pack;

import com.aidlc.core.Json;
import com.aidlc.core.pack.PackModel.AgentDef;
import com.aidlc.core.pack.PackModel.Capabilities;
import com.aidlc.core.pack.PackModel.KnowledgeDoc;
import com.aidlc.core.pack.PackModel.McpServerDef;
import com.aidlc.core.pack.PackModel.Persona;
import com.aidlc.core.pack.PackModel.EpicFlow;
import com.aidlc.core.pack.PackModel.Phase;
import com.aidlc.core.pack.PackModel.RuleDef;
import com.aidlc.core.pack.PackModel.SkillDef;
import com.fasterxml.jackson.databind.JsonNode;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * A loaded, vendor-neutral AIDLC pack (see aidlc-pack/pack.yaml).
 * Immutable: reload with {@link #load(Path)} after the files change.
 */
public final class Pack {

    private final Path dir;
    private final String name;
    private final String version;
    private final List<Persona> personas;
    private final List<Phase> phases;
    private final Map<String, AgentDef> agents;
    private final Map<String, RuleDef> rules;
    private final Map<String, SkillDef> skills;
    private final List<KnowledgeDoc> knowledge;
    private final Map<String, McpServerDef> mcp;
    private final Map<String, String> modelAliases;
    private final EpicFlow epicFlow;

    private Pack(Path dir, String name, String version, List<Persona> personas, List<Phase> phases,
                 Map<String, AgentDef> agents, Map<String, RuleDef> rules, Map<String, SkillDef> skills,
                 List<KnowledgeDoc> knowledge, Map<String, McpServerDef> mcp, Map<String, String> modelAliases,
                 EpicFlow epicFlow) {
        this.dir = dir;
        this.name = name;
        this.version = version;
        this.personas = personas;
        this.phases = phases;
        this.agents = agents;
        this.rules = rules;
        this.skills = skills;
        this.knowledge = knowledge;
        this.mcp = mcp;
        this.modelAliases = modelAliases;
        this.epicFlow = epicFlow;
    }

    public static Pack load(Path dir) {
        Path packDir = dir.toAbsolutePath().normalize();
        if (!Files.isRegularFile(packDir.resolve("pack.yaml"))) {
            throw new IllegalArgumentException("Not an AIDLC pack (no pack.yaml): " + packDir);
        }
        try {
            JsonNode packYaml = Json.YAML.readTree(packDir.resolve("pack.yaml").toFile());
            List<Persona> personas = new ArrayList<>();
            for (JsonNode node : Json.YAML.readTree(packDir.resolve("personas.yaml").toFile()).path("personas")) {
                personas.add(new Persona(text(node, "id"), text(node, "name"), text(node, "description"),
                        text(node, "color"), strings(node.path("agents")), strings(node.path("approves"))));
            }
            List<Phase> phases = new ArrayList<>();
            JsonNode lifecycle = Json.YAML.readTree(packDir.resolve("lifecycle.yaml").toFile());
            for (JsonNode node : lifecycle.path("phases")) {
                phases.add(new Phase(text(node, "id"), text(node, "title"), text(node, "group"), text(node, "persona"),
                        text(node, "approver"), strings(node.path("agents")), strings(node.path("outputs")),
                        text(node, "description"), text(node, "when"), node.path("placeholder").asBoolean(false),
                        node.path("manualApproval").asBoolean(false)));
            }
            EpicFlow epic = EpicFlow.defaults();
            JsonNode epicNode = lifecycle.path("epic");
            if (epicNode.isObject()) {
                List<String> epicPhases = strings(epicNode.path("phases"));
                epic = new EpicFlow(epicPhases.isEmpty() ? epic.phases() : epicPhases,
                        epicNode.hasNonNull("splitAfter") ? text(epicNode, "splitAfter") : epic.splitAfter(),
                        epicNode.hasNonNull("storyStartsAt") ? text(epicNode, "storyStartsAt") : epic.storyStartsAt());
            }
            Map<String, String> aliases = new LinkedHashMap<>();
            Path models = packDir.resolve("models.yaml");
            if (Files.isRegularFile(models)) {
                Json.YAML.readTree(models.toFile()).path("aliases").fields()
                        .forEachRemaining(e -> aliases.put(e.getKey(), e.getValue().asText("")));
            }
            return new Pack(packDir, text(packYaml, "name"), text(packYaml, "version"),
                    List.copyOf(personas), List.copyOf(phases), loadAgents(packDir), loadRules(packDir),
                    loadSkills(packDir), loadKnowledge(packDir), loadMcp(packDir), aliases, epic);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot load pack " + packDir, e);
        }
    }

    private static Map<String, AgentDef> loadAgents(Path packDir) throws IOException {
        Map<String, AgentDef> result = new LinkedHashMap<>();
        for (Path file : markdownFiles(packDir.resolve("agents"))) {
            FrontMatter fm = FrontMatter.parse(read(file));
            String id = fm.string("id", stripExtension(file.getFileName().toString()));
            JsonNode caps = Json.MAPPER.valueToTree(fm.meta().getOrDefault("capabilities", Map.of()));
            Capabilities capabilities = new Capabilities(caps.path("read").asBoolean(true),
                    strings(caps.path("write")), strings(caps.path("bash")), strings(caps.path("mcp")));
            JsonNode meta = Json.MAPPER.valueToTree(fm.meta());
            result.put(id, new AgentDef(id, fm.string("name", id), fm.string("description", ""),
                    fm.string("persona", ""), fm.string("phase", ""), fm.string("model", "strong"),
                    fm.string("icon", "bot"), capabilities, strings(meta.path("skills")),
                    strings(meta.path("rules")), strings(meta.path("inputs")), strings(meta.path("outputs")),
                    fm.body(), relative(packDir, file)));
        }
        return Collections.unmodifiableMap(result);
    }

    private static Map<String, RuleDef> loadRules(Path packDir) throws IOException {
        Map<String, RuleDef> result = new LinkedHashMap<>();
        for (Path file : markdownFiles(packDir.resolve("rules"))) {
            FrontMatter fm = FrontMatter.parse(read(file));
            String id = fm.string("id", stripExtension(file.getFileName().toString()));
            JsonNode meta = Json.MAPPER.valueToTree(fm.meta());
            result.put(id, new RuleDef(id, fm.string("title", id), fm.string("applies", "always"),
                    strings(meta.path("globs")), fm.body(), relative(packDir, file)));
        }
        return Collections.unmodifiableMap(result);
    }

    private static Map<String, SkillDef> loadSkills(Path packDir) throws IOException {
        Map<String, SkillDef> result = new LinkedHashMap<>();
        Path skillsDir = packDir.resolve("skills");
        if (!Files.isDirectory(skillsDir)) {
            return result;
        }
        try (Stream<Path> dirs = Files.list(skillsDir)) {
            for (Path dir : dirs.filter(Files::isDirectory).sorted().toList()) {
                Path file = dir.resolve("SKILL.md");
                if (!Files.isRegularFile(file)) {
                    continue;
                }
                FrontMatter fm = FrontMatter.parse(read(file));
                String id = fm.string("name", dir.getFileName().toString());
                result.put(id, new SkillDef(id, id, fm.string("description", ""), fm.body(), relative(packDir, file)));
            }
        }
        return Collections.unmodifiableMap(result);
    }

    private static List<KnowledgeDoc> loadKnowledge(Path packDir) throws IOException {
        List<KnowledgeDoc> result = new ArrayList<>();
        Path dir = packDir.resolve("knowledge");
        if (!Files.isDirectory(dir)) {
            return result;
        }
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.filter(Files::isRegularFile).sorted().toList()) {
                String fileName = file.getFileName().toString();
                if (fileName.endsWith(".md")) {
                    FrontMatter fm = FrontMatter.parse(read(file));
                    JsonNode meta = Json.MAPPER.valueToTree(fm.meta());
                    result.add(new KnowledgeDoc(fm.string("id", stripExtension(fileName)), fm.string("title", fileName),
                            strings(meta.path("personas")), relative(packDir, file)));
                } else if (fileName.equals("repos.yaml")) {
                    result.add(new KnowledgeDoc("repos", "Repository catalog",
                            List.of("architect", "developer", "devops", "qa"), relative(packDir, file)));
                } else {
                    result.add(new KnowledgeDoc(stripExtension(fileName), fileName, List.of(), relative(packDir, file)));
                }
            }
        }
        return List.copyOf(result);
    }

    private static Map<String, McpServerDef> loadMcp(Path packDir) throws IOException {
        Map<String, McpServerDef> result = new LinkedHashMap<>();
        Path dir = packDir.resolve("mcp");
        if (!Files.isDirectory(dir)) {
            return result;
        }
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                JsonNode node = Json.MAPPER.readTree(file.toFile());
                Map<String, String> env = new LinkedHashMap<>();
                node.path("env").fields().forEachRemaining(e -> env.put(e.getKey(), e.getValue().asText()));
                String id = text(node, "id") == null ? stripExtension(file.getFileName().toString()) : text(node, "id");
                result.put(id, new McpServerDef(id, text(node, "description"), text(node, "command"),
                        strings(node.path("args")), env, relative(packDir, file)));
            }
        }
        return Collections.unmodifiableMap(result);
    }

    // ---- accessors -------------------------------------------------------------------------

    public Path dir() {
        return dir;
    }

    /** The folder that holds the pack: the AIDLC home ({aidlc_home} in pack files). */
    public Path home() {
        return dir.getParent();
    }

    public String name() {
        return name;
    }

    public String version() {
        return version;
    }

    public List<Persona> personas() {
        return personas;
    }

    public List<Phase> phases() {
        return phases;
    }

    public Map<String, AgentDef> agents() {
        return agents;
    }

    public Map<String, RuleDef> rules() {
        return rules;
    }

    public Map<String, SkillDef> skills() {
        return skills;
    }

    public List<KnowledgeDoc> knowledge() {
        return knowledge;
    }

    public Map<String, McpServerDef> mcp() {
        return mcp;
    }

    public Map<String, String> modelAliases() {
        return modelAliases;
    }

    public EpicFlow epicFlow() {
        return epicFlow;
    }

    public Optional<Persona> persona(String id) {
        return personas.stream().filter(p -> p.id().equals(id)).findFirst();
    }

    public Optional<Phase> phase(String id) {
        return phases.stream().filter(p -> p.id().equals(id)).findFirst();
    }

    public Optional<AgentDef> agent(String id) {
        return Optional.ofNullable(agents.get(id));
    }

    /** Rules an agent uses: its listed rules plus every "always" rule. */
    public List<RuleDef> rulesFor(AgentDef agent) {
        List<RuleDef> result = new ArrayList<>();
        for (RuleDef rule : rules.values()) {
            if ("always".equals(rule.applies()) || agent.rules().contains(rule.id())) {
                result.add(rule);
            }
        }
        return result;
    }

    public List<SkillDef> skillsFor(AgentDef agent) {
        return agent.skills().stream().map(skills::get).filter(java.util.Objects::nonNull).toList();
    }

    /** Replace the pack placeholders in a text. */
    public String substitute(String text, String workflowKey) {
        String home = home().toString().replace('\\', '/');
        String result = text.replace("{aidlc_home}", home.startsWith("/") ? home.substring(1) : home);
        return workflowKey == null ? result : result.replace("{key}", workflowKey);
    }

    // ---- helpers -------------------------------------------------------------------------------

    private static List<Path> markdownFiles(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(p -> p.toString().endsWith(".md")).sorted(Comparator.naturalOrder()).toList();
        }
    }

    private static String read(Path file) throws IOException {
        return Files.readString(file, StandardCharsets.UTF_8);
    }

    private static String relative(Path base, Path file) {
        return base.relativize(file).toString().replace('\\', '/');
    }

    private static String stripExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? fileName : fileName.substring(0, dot);
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private static List<String> strings(JsonNode node) {
        List<String> result = new ArrayList<>();
        if (node != null && node.isArray()) {
            node.forEach(n -> result.add(n.isTextual() ? n.asText() : n.toString()));
        }
        return List.copyOf(result);
    }
}
