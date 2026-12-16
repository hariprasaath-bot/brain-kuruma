package com.aidlc.wm.run;

import com.aidlc.core.FileUtil;
import com.aidlc.core.Json;
import com.aidlc.core.run.Metrics;
import com.aidlc.core.run.RunSpec;
import com.aidlc.wm.api.ApiException;
import com.aidlc.wm.config.AppPaths;
import com.aidlc.wm.settings.Settings;
import com.aidlc.wm.settings.SettingsService;
import com.aidlc.wm.workflow.Workflow;
import com.aidlc.wm.workflow.WorkflowService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Stream;

/**
 * Starts the Factory CLI as a subprocess for each agent run, records its JSONL event stream,
 * fans it out to the UI over SSE, and hands the result back to the workflow when it exits.
 */
@Service
public class RunService {

    private static final Logger log = LoggerFactory.getLogger(RunService.class);
    private static final DateTimeFormatter ID = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final AppPaths paths;
    private final SettingsService settings;
    private final WorkflowService workflows;
    private final HarnessService harnesses;
    private final com.aidlc.wm.pack.PackService packs;
    private final Map<String, RunChannel> channels = new ConcurrentHashMap<>();
    private final Map<String, Process> processes = new ConcurrentHashMap<>();
    private final Map<String, Run> active = new ConcurrentHashMap<>();

    public RunService(AppPaths paths, SettingsService settings, WorkflowService workflows,
                      HarnessService harnesses, com.aidlc.wm.pack.PackService packs) {
        this.paths = paths;
        this.settings = settings;
        this.workflows = workflows;
        this.harnesses = harnesses;
        this.packs = packs;
    }

    /** Runs still marked running from an earlier process will never finish: fail them. */
    @PostConstruct
    void recoverOrphans() {
        if (!Files.isDirectory(paths.runsDir())) {
            return;
        }
        try (Stream<Path> dirs = Files.list(paths.runsDir())) {
            for (Path dir : dirs.toList()) {
                Run run = read(dir.getFileName().toString());
                if (run != null && Run.RUNNING.equals(run.status)) {
                    run.status = Run.FAILED;
                    run.error = "Workflow Manager restarted during the run";
                    run.finishedAt = Instant.now().toString();
                    save(run);
                    workflows.failOrphanedRun(run.workflowKey, run.phase, run.id);
                }
            }
        } catch (Exception e) {
            log.warn("Could not check old runs: {}", e.getMessage());
        }
    }

    public Run start(String key, String phaseId, String agentId, String harness, String prompt, String persona) {
        if (!Files.exists(paths.factoryCliJar())) {
            throw ApiException.badRequest("Factory CLI jar not found at " + paths.factoryCliJar()
                    + ". Build it with: cd backend && mvn -q package -DskipTests");
        }
        String harnessId = harness == null || harness.isBlank() ? settings.get().harness.defaultHarness : harness;
        Map<String, Object> h = harnesses.get(harnessId);
        if (h == null) {
            throw ApiException.badRequest("Unknown harness " + harnessId);
        }
        if (!Boolean.TRUE.equals(h.get("available"))) {
            throw ApiException.badRequest(String.valueOf(h.get("note")));
        }
        if ("opencode".equals(harnessId)) {
            String problem = openCodeModelProblem(settings.get());
            if (problem != null) {
                throw ApiException.badRequest(problem);
            }
        }
        String runId = LocalDateTime.now().format(ID) + "-" + Integer.toHexString(ThreadLocalRandom.current().nextInt(0x1000, 0xffff));
        Workflow.PhaseState ps = workflows.startRun(key, phaseId, agentId, persona, runId);
        Workflow wf = workflows.get(key);
        Settings s = settings.get();

        Run run = new Run();
        run.id = runId;
        run.workflowKey = key;
        run.phase = phaseId;
        run.agent = agentId;
        run.harness = harnessId;
        run.persona = persona;
        run.prompt = prompt;
        run.model = switch (harnessId) {
            case "opencode" -> !s.byom.model.isBlank() ? "byom/" + s.byom.model
                    : orDefault(s.harness.opencodeModel, "opencode default");
            case "cursor" -> orDefault(s.harness.cursorModel, "cursor default");
            case "claude" -> orDefault(s.harness.claudeModel, "claude default");
            default -> "unknown";
        };
        run.startedAt = Instant.now().toString();
        Path runDir = paths.runsDir().resolve(runId);

        // An agent that discovers repositories (SME) chooses them fresh on every run; later agents
        // get the repositories it chose, cloned for them by the Factory CLI.
        boolean discovers = packs.pack().agent(agentId).map(a -> a.skills().contains("repo-discovery")).orElse(false);
        List<RunSpec.RepoRef> repos = discovers ? List.of() : wf.repos.stream()
                .map(r -> new RunSpec.RepoRef(r.name, r.url, r.defaultBranch)).toList();
        Map<String, String> commands = new HashMap<>();
        for (String id : List.of("opencode", "cursor", "claude")) {
            commands.put(id, harnesses.command(id));
        }
        Object branch = wf.state.get("branch");
        Object baseBranch = wf.state.get("baseBranch");
        RunSpec spec = new RunSpec(runId, key, wf.title, phaseId, agentId, harnessId, persona, prompt,
                workflows.openFeedback(wf, ps), paths.packDir().toString(), workflows.docsDir(key).toString(),
                runDir.resolve("out").toString(), settings.workspaceRoot(), paths.deploymentsDir().toString(),
                s.workspace.keepWorkspace, new RunSpec.ModelSpec(s.byom.baseUrl, s.byom.model), commands, repos,
                branch == null ? null : branch.toString(), baseBranch == null ? null : baseBranch.toString(),
                wf.state, new RunSpec.JiraSpec(s.jira.configured() ? s.jira.baseUrl : null, s.jira.authType, s.jira.email),
                s.gitlab.baseUrl, Map.of("opencode", s.harness.opencodeModel, "cursor", s.harness.cursorModel,
                        "claude", s.harness.claudeModel));
        Path specFile = runDir.resolve("spec.json");
        FileUtil.write(specFile, Json.pretty(spec));
        save(run);

        RunChannel channel = new RunChannel();
        channels.put(runId, channel);
        active.put(runId, run);
        try {
            String java = ProcessHandle.current().info().command().orElse("java");
            ProcessBuilder pb = new ProcessBuilder(java, "-jar", paths.factoryCliJar().toString(), "run", "--spec", specFile.toString())
                    .directory(paths.home().toFile())
                    .redirectError(ProcessBuilder.Redirect.appendTo(runDir.resolve("factory-cli.log").toFile()));
            Map<String, String> env = pb.environment();
            List.of("BYOM_API_KEY", "JIRA_URL", "JIRA_USERNAME", "JIRA_API_TOKEN", "JIRA_PERSONAL_TOKEN", "GITLAB_TOKEN")
                    .forEach(env::remove);
            env.putAll(settings.secretEnv());
            Process process = pb.start();
            process.getOutputStream().close();
            processes.put(runId, process);
            Thread reader = Thread.ofVirtual().name("run-" + runId + "-out").start(() -> readEvents(run, process, runDir, channel));
            Thread.ofVirtual().name("run-" + runId + "-wait").start(() -> awaitExit(run, process, reader, runDir, channel));
        } catch (Exception e) {
            active.remove(runId);
            finish(run, Run.FAILED, -1, "Could not start the Factory CLI: " + e.getMessage(), runDir, channel, null);
        }
        return run;
    }

    /**
     * OpenCode needs an explicit model. Without one it falls back to whatever it last used or a
     * hosted default, which fails with "no API key" on a fresh machine, or quietly sends the code to a
     * model nobody chose.
     */
    static String openCodeModelProblem(Settings s) {
        boolean byomUrl = s.byom.baseUrl != null && !s.byom.baseUrl.isBlank();
        boolean byomModel = s.byom.model != null && !s.byom.model.isBlank();
        if (byomUrl != byomModel) {
            return "Bring your own model is half filled in: set both the base URL and the model name in Settings, or clear both.";
        }
        if (byomUrl) {
            boolean local = s.byom.baseUrl.matches("(?i)https?://(localhost|127\\.0\\.0\\.1|\\[::1\\])([:/].*)?");
            if ((s.byom.apiKey == null || s.byom.apiKey.isBlank()) && !local) {
                return "Bring your own model has no API key. Add your gateway's key in Settings → Bring your own model "
                        + "(it is stored only on this machine). Only a local endpoint such as Ollama on localhost may run without one.";
            }
            return null;
        }
        if (s.harness.opencodeModel == null || s.harness.opencodeModel.isBlank()) {
            return "OpenCode has no model to use. Set Settings → Bring your own model (your company's OpenAI-compatible "
                    + "gateway: base URL, model and API key), or Settings → Harnesses → OpenCode model "
                    + "(a model OpenCode is signed in to; run `opencode models` to list them).";
        }
        return null;
    }

    private static String orDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private void readEvents(Run run, Process process, Path runDir, RunChannel channel) {
        Path eventsFile = runDir.resolve("events.jsonl");
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
             BufferedWriter writer = Files.newBufferedWriter(eventsFile, StandardCharsets.UTF_8,
                     StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                JsonNode event;
                try {
                    event = Json.MAPPER.readTree(line);
                    if (!event.isObject() || !event.has("type")) {
                        throw new IllegalArgumentException();
                    }
                } catch (Exception e) {
                    ObjectNode raw = Json.MAPPER.createObjectNode();
                    raw.put("seq", channel.lastSeq() + 1);
                    raw.put("ts", Instant.now().toString());
                    raw.put("type", "raw");
                    raw.put("message", line);
                    event = raw;
                }
                if (event.has("metrics") && event.get("metrics").isObject()) {
                    run.metrics = Json.MAPPER.convertValue(event.get("metrics"), Metrics.Snapshot.class);
                }
                if ("run.finished".equals(event.path("type").asText())) {
                    // The Workflow Manager emits its own run.finished once the result is merged into the
                    // workflow, so the UI refreshes into the final state.
                    continue;
                }
                writer.write(event.toString());
                writer.newLine();
                writer.flush();
                channel.add(event);
            }
        } catch (Exception e) {
            log.debug("Event stream of {} ended: {}", run.id, e.getMessage());
        }
    }

    private void awaitExit(Run run, Process process, Thread reader, Path runDir, RunChannel channel) {
        int exit;
        try {
            exit = process.waitFor();
            // A UAT app started by the CLI can inherit its stdout on Windows; don't wait for EOF forever.
            reader.join(3000);
            if (reader.isAlive()) {
                process.getInputStream().close();
                reader.join(1000);
            }
        } catch (Exception e) {
            exit = -1;
        }
        processes.remove(run.id);
        Map<String, Object> stateUpdate = Map.of();
        String error = null;
        String status = exit == 0 ? Run.SUCCEEDED : Run.FAILED;
        Path result = runDir.resolve("out/result.json");
        if (Files.exists(result)) {
            try {
                JsonNode r = Json.MAPPER.readTree(result.toFile());
                stateUpdate = Json.MAPPER.convertValue(r.path("stateUpdate"), new TypeReference<Map<String, Object>>() { });
                if (stateUpdate == null) {
                    stateUpdate = Map.of();
                }
                error = r.path("error").isTextual() ? r.path("error").asText() : null;
                if (r.has("metrics")) {
                    run.metrics = Json.MAPPER.convertValue(r.get("metrics"), Metrics.Snapshot.class);
                }
            } catch (Exception e) {
                error = "Cannot read result.json: " + e.getMessage();
            }
        } else if (exit != 0) {
            error = "Factory CLI exited with code " + exit + " (see data/runs/" + run.id + "/factory-cli.log)";
        }
        if (Run.CANCELLED.equals(run.status)) {
            status = Run.CANCELLED;
            error = "Cancelled by " + run.persona;
        }
        finish(run, status, exit, error, runDir, channel, stateUpdate);
    }

    private void finish(Run run, String status, int exit, String error, Path runDir, RunChannel channel, Map<String, Object> stateUpdate) {
        run.status = status;
        run.exitCode = exit;
        run.error = Run.SUCCEEDED.equals(status) ? null : error;
        run.finishedAt = Instant.now().toString();
        run.durationMs = java.time.Duration.between(Instant.parse(run.startedAt), Instant.parse(run.finishedAt)).toMillis();
        save(run);
        active.remove(run.id);
        try {
            workflows.finishRun(run.workflowKey, run.phase, run.id, status, run.agent, run.harness,
                    stateUpdate == null ? Map.of() : stateUpdate, runDir.resolve("out/artifacts").resolve(run.phase), run.error);
        } catch (Exception e) {
            log.error("Could not merge run {} into workflow {}", run.id, run.workflowKey, e);
        }
        ObjectNode finished = Json.MAPPER.createObjectNode();
        finished.put("seq", channel.lastSeq() + 1);
        finished.put("ts", run.finishedAt);
        finished.put("type", "run.finished");
        finished.put("status", status);
        finished.put("message", run.error != null ? run.error
                : Run.SUCCEEDED.equals(status) ? "Artifacts handed to the workflow, waiting for approval" : "Run " + status);
        finished.set("metrics", Json.MAPPER.valueToTree(run.metrics));
        appendEvent(runDir, finished);
        channel.add(finished);
        channel.finish();
    }

    public Run cancel(String runId, String persona) {
        Run run = active.get(runId);
        if (run == null) {
            Run stored = get(runId);
            throw ApiException.conflict("Run " + runId + " is " + stored.status);
        }
        run.status = Run.CANCELLED;
        if (persona != null) {
            run.persona = persona;
        }
        Process process = processes.get(runId);
        if (process != null) {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
            process.destroyForcibly();
        }
        Path workspace = Path.of(settings.workspaceRoot()).resolve(run.workflowKey).resolve(run.phase + "-" + run.id);
        Thread.ofVirtual().start(() -> {
            try {
                Thread.sleep(1500);
                FileUtil.deleteRecursively(workspace);
            } catch (Exception e) {
                log.warn("Could not remove workspace {}: {}", workspace, e.getMessage());
            }
        });
        return run;
    }

    public java.util.Set<String> activeRunIds() {
        return java.util.Set.copyOf(active.keySet());
    }

    /** Cancel every running agent and wait (up to the timeout) until their results are recorded. */
    public int cancelAll(int timeoutSeconds) {
        java.util.Set<String> ids = activeRunIds();
        for (String id : ids) {
            try {
                cancel(id, "demo-reset");
            } catch (Exception e) {
                log.debug("Cancel {}: {}", id, e.getMessage());
            }
        }
        long deadline = System.currentTimeMillis() + timeoutSeconds * 1000L;
        while (!active.isEmpty() && System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        channels.clear();
        return ids.size();
    }

    public Run get(String runId) {
        Run live = active.get(runId);
        if (live != null) {
            return live;
        }
        Run run = read(runId);
        if (run == null) {
            throw ApiException.notFound("No run " + runId);
        }
        return run;
    }

    public List<Run> forWorkflow(String key) {
        Workflow wf = workflows.get(key);
        List<Run> runs = new ArrayList<>();
        for (Workflow.PhaseState ps : wf.phases) {
            for (String id : ps.runs) {
                Run live = active.get(id);
                Run run = live != null ? live : read(id);
                if (run != null) {
                    runs.add(run);
                }
            }
        }
        runs.sort(Comparator.comparing((Run r) -> r.startedAt).reversed());
        return runs;
    }

    public SseEmitter events(String runId) {
        get(runId);
        SseEmitter emitter = new SseEmitter(0L);
        RunChannel channel = channels.get(runId);
        if (channel == null) {
            channel = replayFromDisk(runId);
        }
        channel.subscribe(emitter);
        return emitter;
    }

    private RunChannel replayFromDisk(String runId) {
        RunChannel channel = new RunChannel();
        Path file = paths.runsDir().resolve(runId).resolve("events.jsonl");
        if (Files.exists(file)) {
            try (Stream<String> lines = Files.lines(file, StandardCharsets.UTF_8)) {
                lines.filter(l -> !l.isBlank()).forEach(l -> {
                    try {
                        channel.add(Json.MAPPER.readTree(l));
                    } catch (Exception ignored) {
                        // skip a broken line
                    }
                });
            } catch (Exception e) {
                log.warn("Cannot replay {}: {}", runId, e.getMessage());
            }
        }
        channel.finish();
        return channel;
    }

    private void appendEvent(Path runDir, JsonNode event) {
        try {
            Files.writeString(runDir.resolve("events.jsonl"), event.toString() + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception e) {
            log.warn("Cannot write event: {}", e.getMessage());
        }
    }

    private void save(Run run) {
        FileUtil.write(paths.runsDir().resolve(run.id).resolve("run.json"), Json.pretty(run));
    }

    private Run read(String runId) {
        if (runId == null || !runId.matches("[A-Za-z0-9-]+")) {
            return null;
        }
        Path file = paths.runsDir().resolve(runId).resolve("run.json");
        if (!Files.exists(file)) {
            return null;
        }
        try {
            return Json.MAPPER.readValue(file.toFile(), Run.class);
        } catch (Exception e) {
            return null;
        }
    }
}
