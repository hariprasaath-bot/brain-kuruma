package com.aidlc.wm.demo;

import com.aidlc.core.FileUtil;
import com.aidlc.wm.config.AppPaths;
import com.aidlc.wm.monitoring.MonitoringService;
import com.aidlc.wm.run.RunService;
import com.aidlc.wm.settings.SettingsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Puts the demo back to its starting point: no workflows or runs, no UAT apps, empty workspaces
 * and freshly initialised sample git remotes (feature branches gone). Settings are kept.
 */
@Service
public class DemoResetService {

    private static final Logger log = LoggerFactory.getLogger(DemoResetService.class);
    private static final Set<String> SKIP = Set.of("target", "node_modules", ".git", ".angular", "dist");

    private final AppPaths paths;
    private final RunService runs;
    private final SettingsService settings;
    private final MonitoringService monitoring;

    public DemoResetService(AppPaths paths, RunService runs, SettingsService settings, MonitoringService monitoring) {
        this.paths = paths;
        this.runs = runs;
        this.settings = settings;
        this.monitoring = monitoring;
    }

    /** What a reset would remove. */
    public Map<String, Object> preview() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("workflows", countDirs(paths.workflowsDir()));
        m.put("runs", countDirs(paths.runsDir()));
        m.put("activeRuns", runs.activeRunIds().size());
        m.put("uatApps", runningUats().size());
        m.put("remotes", sampleSources().stream().map(p -> p.getFileName().toString()).toList());
        return m;
    }

    public synchronized Map<String, Object> reset() {
        Map<String, Object> before = preview();
        int cancelled = runs.cancelAll(15);
        int stopped = 0;
        for (ProcessHandle uat : runningUats()) {
            uat.destroy();
            try {
                uat.onExit().get(10, TimeUnit.SECONDS);
            } catch (Exception e) {
                uat.destroyForcibly();
            }
            stopped++;
        }
        List<String> errors = new ArrayList<>();
        // Windows frees a stopped process's file handles a moment after it exits: retry briefly.
        deleteWithRetry(paths.deploymentsDir(), errors);
        deleteWithRetry(paths.workflowsDir(), errors);
        deleteWithRetry(paths.runsDir(), errors);
        clearChildren(Path.of(settings.workspaceRoot()), errors);

        List<String> remotes = new ArrayList<>();
        for (Path source : sampleSources()) {
            String name = source.getFileName().toString();
            try {
                resetRemote(source, remotesDir().resolve(name + ".git"));
                remotes.add(name);
            } catch (Exception e) {
                log.warn("Could not reset remote {}: {}", name, e.getMessage());
                errors.add(name + ": " + e.getMessage());
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("workflowsRemoved", before.get("workflows"));
        result.put("runsRemoved", before.get("runs"));
        result.put("runsCancelled", cancelled);
        result.put("uatStopped", stopped);
        result.put("remotesReset", remotes);
        result.put("incidentsRemoved", monitoring.reset());
        result.put("errors", errors);
        log.info("Demo reset: {}", result);
        return result;
    }

    // ---- internals ------------------------------------------------------------------------------

    private Path remotesDir() {
        return paths.home().resolve("samples").resolve("remotes");
    }

    /** Sample projects with a matching local remote (samples/<name> → samples/remotes/<name>.git). */
    private List<Path> sampleSources() {
        Path samples = paths.home().resolve("samples");
        if (!Files.isDirectory(samples)) {
            return List.of();
        }
        try (Stream<Path> dirs = Files.list(samples)) {
            return dirs.filter(Files::isDirectory)
                    .filter(d -> !d.getFileName().toString().equals("remotes"))
                    .filter(d -> Files.exists(d.resolve("pom.xml")) || Files.exists(d.resolve("package.json")))
                    .sorted().toList();
        } catch (Exception e) {
            return List.of();
        }
    }

    private List<ProcessHandle> runningUats() {
        List<ProcessHandle> result = new ArrayList<>();
        if (!Files.isDirectory(paths.deploymentsDir())) {
            return result;
        }
        try (Stream<Path> dirs = Files.list(paths.deploymentsDir())) {
            for (Path dir : dirs.toList()) {
                Path pid = dir.resolve("uat.pid");
                if (Files.exists(pid)) {
                    try {
                        ProcessHandle.of(Long.parseLong(Files.readString(pid).trim()))
                                .filter(ProcessHandle::isAlive)
                                .filter(h -> h.info().command().map(c -> c.toLowerCase().contains("java")).orElse(true))
                                .ifPresent(result::add);
                    } catch (Exception ignored) {
                        // stale pid file
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Cannot scan deployments: {}", e.getMessage());
        }
        return result;
    }

    private void resetRemote(Path source, Path remote) throws Exception {
        Path tmp = Files.createTempDirectory("aidlc-reset-");
        try {
            FileUtil.deleteRecursively(remote);
            Files.createDirectories(remote.getParent());
            git(remote.getParent(), "init", "--quiet", "--bare", remote.toString());
            // symbolic-ref rather than --initial-branch, which needs git 2.28+.
            git(remote.getParent(), "--git-dir=" + remote, "symbolic-ref", "HEAD", "refs/heads/main");
            Path work = tmp.resolve("repo");
            git(tmp, "clone", "--quiet", remote.toString(), work.toString());
            copySource(source, work);
            git(work, "symbolic-ref", "HEAD", "refs/heads/main");
            git(work, "add", "-A");
            git(work, "-c", "user.name=AIDLC Demo", "-c", "user.email=aidlc-demo@example.local",
                    "commit", "--quiet", "-m", "Initial " + source.getFileName());
            git(work, "push", "--quiet", "origin", "main");
        } finally {
            FileUtil.deleteRecursively(tmp);
        }
    }

    private static void copySource(Path source, Path target) throws Exception {
        try (Stream<Path> files = Files.walk(source)) {
            for (Path p : files.toList()) {
                Path rel = source.relativize(p);
                boolean skipped = false;
                for (Path part : rel) {
                    if (SKIP.contains(part.toString())) {
                        skipped = true;
                        break;
                    }
                }
                if (skipped || rel.toString().isEmpty()) {
                    continue;
                }
                Path dest = target.resolve(rel.toString());
                if (Files.isDirectory(p)) {
                    Files.createDirectories(dest);
                } else {
                    Files.createDirectories(dest.getParent());
                    Files.copy(p, dest, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private static void git(Path dir, String... args) throws Exception {
        List<String> command = new ArrayList<>();
        command.add("git");
        command.addAll(List.of(args));
        ProcessBuilder pb = new ProcessBuilder(command).directory(dir.toFile()).redirectErrorStream(true);
        pb.environment().put("GIT_TERMINAL_PROMPT", "0");
        Process process = pb.start();
        process.getOutputStream().close();
        String output = new String(process.getInputStream().readAllBytes());
        if (!process.waitFor(120, TimeUnit.SECONDS) || process.exitValue() != 0) {
            throw new IllegalStateException("git " + String.join(" ", args) + " failed: " + output.trim());
        }
    }

    private static void clearChildren(Path dir, List<String> errors) {
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (Stream<Path> children = Files.list(dir)) {
            children.toList().forEach(child -> deleteWithRetry(child, errors));
        } catch (Exception e) {
            errors.add("Cannot clear " + dir + ": " + e.getMessage());
        }
    }

    private static void deleteWithRetry(Path path, List<String> errors) {
        Exception last = null;
        for (int attempt = 0; attempt < 20; attempt++) {
            try {
                FileUtil.deleteRecursively(path);
                return;
            } catch (Exception e) {
                last = e;
                try {
                    Thread.sleep(500);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        String cause = last.getCause() == null ? last.getMessage() : last.getCause().getMessage();
        log.warn("Cannot delete {}: {}", path, cause);
        errors.add("Could not delete " + path.getFileName() + " (" + cause + "). Close whatever uses it and reset again.");
    }

    private static int countDirs(Path dir) {
        if (!Files.isDirectory(dir)) {
            return 0;
        }
        try (Stream<Path> s = Files.list(dir)) {
            return (int) s.filter(Files::isDirectory).count();
        } catch (Exception e) {
            return 0;
        }
    }
}
