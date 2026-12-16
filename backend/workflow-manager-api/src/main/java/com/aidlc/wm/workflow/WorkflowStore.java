package com.aidlc.wm.workflow;

import com.aidlc.core.FileUtil;
import com.aidlc.core.Json;
import com.aidlc.wm.config.AppPaths;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * File storage, no database: data/workflows/{key}/workflow.json plus docs/ (requirement.md,
 * state.json and one folder per phase with the agents' artifacts — the hand-over between phases).
 */
@Component
public class WorkflowStore {

    private final AppPaths paths;

    public WorkflowStore(AppPaths paths) {
        this.paths = paths;
    }

    public Path dir(String key) {
        return paths.workflowsDir().resolve(key);
    }

    public Path docsDir(String key) {
        return dir(key).resolve("docs");
    }

    public boolean exists(String key) {
        return Files.exists(dir(key).resolve("workflow.json"));
    }

    public Workflow load(String key) {
        Path file = dir(key).resolve("workflow.json");
        if (!Files.exists(file)) {
            return null;
        }
        try {
            return Json.MAPPER.readValue(file.toFile(), Workflow.class);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public void save(Workflow workflow) {
        Path file = dir(workflow.key).resolve("workflow.json");
        Path tmp = file.resolveSibling("workflow.json.tmp");
        FileUtil.write(tmp, Json.pretty(workflow));
        try {
            Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            try {
                Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e2) {
                throw new UncheckedIOException(e2);
            }
        }
    }

    public List<Workflow> all() {
        List<Workflow> result = new ArrayList<>();
        if (!Files.isDirectory(paths.workflowsDir())) {
            return result;
        }
        try (Stream<Path> dirs = Files.list(paths.workflowsDir())) {
            for (Path dir : dirs.filter(Files::isDirectory).toList()) {
                Workflow wf = load(dir.getFileName().toString());
                if (wf != null) {
                    result.add(wf);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        result.sort(Comparator.comparing((Workflow w) -> w.updatedAt == null ? "" : w.updatedAt).reversed());
        return result;
    }
}
