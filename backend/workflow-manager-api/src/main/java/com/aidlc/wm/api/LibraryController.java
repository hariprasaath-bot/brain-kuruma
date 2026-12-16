package com.aidlc.wm.api;

import com.aidlc.core.FileUtil;
import com.aidlc.core.pack.Pack;
import com.aidlc.core.pack.PackModel.AgentDef;
import com.aidlc.wm.config.AppPaths;
import com.aidlc.wm.pack.PackService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The AIDLC pack as a library: browse it per persona, read and publish edits. */
@RestController
@RequestMapping("/api/library")
public class LibraryController {

    private static final Set<String> EDITABLE = Set.of(".md", ".yaml", ".yml", ".json");

    private final PackService packs;
    private final AppPaths paths;

    public LibraryController(PackService packs, AppPaths paths) {
        this.packs = packs;
        this.paths = paths;
    }

    public record FileBody(String path, String content) {
    }

    @GetMapping
    public Map<String, Object> library(@RequestParam(required = false) String persona) {
        Pack pack = packs.pack();
        boolean all = persona == null || persona.isBlank();
        List<AgentDef> agents = pack.agents().values().stream().filter(a -> all || a.persona().equals(persona)).toList();
        Set<String> rules = new HashSet<>();
        Set<String> skills = new HashSet<>();
        agents.forEach(a -> {
            pack.rulesFor(a).forEach(r -> rules.add(r.id()));
            skills.addAll(a.skills());
        });
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("agents", agents.stream().map(MetaController::agent).toList());
        result.put("rules", pack.rules().values().stream().filter(r -> all || rules.contains(r.id())).map(r -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.id());
            m.put("title", r.title());
            m.put("applies", r.applies());
            m.put("globs", r.globs());
            m.put("path", r.path());
            return m;
        }).toList());
        result.put("skills", pack.skills().values().stream().filter(s -> all || skills.contains(s.id())).map(s -> Map.of(
                "id", s.id(), "name", s.name(), "description", s.description(), "path", s.path())).toList());
        result.put("knowledge", pack.knowledge().stream()
                .filter(k -> all || k.personas().isEmpty() || k.personas().contains(persona))
                .map(k -> Map.of("id", k.id(), "title", k.title(), "personas", k.personas(), "path", k.path())).toList());
        result.put("mcp", pack.mcp().values().stream().map(m -> Map.of("id", m.id(), "path", m.path(),
                "description", m.description() == null ? "" : m.description())).toList());
        result.put("pack", Map.of("name", pack.name(), "version", pack.version(), "dir", paths.packDir().toString()));
        return result;
    }

    @GetMapping("/file")
    public FileBody read(@RequestParam String path) {
        Path file = resolve(path);
        if (!Files.isRegularFile(file)) {
            throw ApiException.notFound("No file " + path);
        }
        return new FileBody(path, FileUtil.read(file));
    }

    /** Publish an edit. The pack is reloaded; an edit that breaks it is rolled back. */
    @PutMapping("/file")
    public synchronized FileBody write(@RequestBody FileBody body) {
        Path file = resolve(body.path());
        if (body.content() == null) {
            throw ApiException.badRequest("content is required");
        }
        String previous = Files.exists(file) ? FileUtil.read(file) : null;
        FileUtil.write(file, body.content());
        try {
            packs.reload();
        } catch (Exception e) {
            if (previous == null) {
                FileUtil.deleteRecursively(file);
            } else {
                FileUtil.write(file, previous);
            }
            packs.reload();
            throw ApiException.badRequest("Not published, the pack would not load: " + e.getMessage());
        }
        return new FileBody(body.path(), body.content());
    }

    private Path resolve(String path) {
        if (path == null || path.isBlank()) {
            throw ApiException.badRequest("path is required");
        }
        String lower = path.toLowerCase();
        if (EDITABLE.stream().noneMatch(lower::endsWith)) {
            throw ApiException.badRequest("Only .md, .yaml and .json files are part of the library");
        }
        try {
            return FileUtil.safeResolve(paths.packDir(), path);
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest(e.getMessage());
        }
    }
}
