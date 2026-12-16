package com.aidlc.cli;

import com.aidlc.cli.harness.ClaudeCodeAdapter;
import com.aidlc.cli.harness.CursorAdapter;
import com.aidlc.cli.harness.HarnessAdapter;
import com.aidlc.cli.harness.OpenCodeAdapter;
import com.aidlc.cli.harness.SimulatorAdapter;
import com.aidlc.core.FileUtil;
import com.aidlc.core.Json;
import com.aidlc.core.pack.Pack;
import com.aidlc.core.pack.PackModel.AgentDef;
import com.aidlc.core.pack.PackModel.KnowledgeDoc;
import com.aidlc.core.pack.PackModel.Phase;
import com.aidlc.core.run.RunEvent;
import com.aidlc.core.run.RunResult;
import com.aidlc.core.run.RunSpec;
import com.fasterxml.jackson.core.type.TypeReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One agent run, start to end:
 * fresh workspace → inputs and knowledge → clone repos → task.md → compile pack for the harness →
 * run harness (events on stdout) → trusted post-steps (UAT) → collect artifacts and state → clean up.
 */
public class FactoryRun {

    private static final Logger log = LoggerFactory.getLogger(FactoryRun.class);

    private final EventSink sink;

    public FactoryRun(EventSink sink) {
        this.sink = sink;
    }

    public static HarnessAdapter adapter(String harness) {
        return switch (harness == null ? "opencode" : harness) {
            case "opencode" -> new OpenCodeAdapter();
            case "cursor" -> new CursorAdapter();
            case "claude" -> new ClaudeCodeAdapter();
            case "simulator" -> new SimulatorAdapter();
            default -> throw new IllegalArgumentException("Unknown harness: " + harness);
        };
    }

    public int run(RunSpec spec) {
        long started = System.currentTimeMillis();
        Path outDir = Path.of(spec.outDir()).toAbsolutePath();
        Path workspace = Path.of(spec.workspaceRoot()).toAbsolutePath()
                .resolve(spec.workflowKey()).resolve(spec.phase() + "-" + spec.runId());
        sink.emit(RunEvent.of("run.started").message(spec.agent() + " on " + spec.harness()).status("running")
                .detail(workspace.toString()).build());
        RunContext ctx = null;
        int exit;
        String error = null;
        Map<String, Object> stateUpdate = new LinkedHashMap<>();
        List<String> artifacts = new ArrayList<>();
        try {
            Pack pack = Pack.load(Path.of(spec.packDir()));
            AgentDef agent = pack.agent(spec.agent())
                    .orElseThrow(() -> new IllegalArgumentException("Unknown agent " + spec.agent()));
            Phase phase = pack.phase(spec.phase())
                    .orElseThrow(() -> new IllegalArgumentException("Unknown phase " + spec.phase()));
            HarnessAdapter adapter = adapter(spec.harness());
            ctx = new RunContext(spec, pack, agent, phase, workspace, sink);
            RunContext run = ctx;
            Runtime.getRuntime().addShutdownHook(new Thread(() -> stopHarness(run)));

            prepareWorkspace(ctx);
            cloneRepos(ctx);
            TaskComposer.write(ctx);
            List<String> compiled = adapter.compile(ctx);
            sink.step("Compiled the AIDLC pack for " + adapter.id() + ": " + String.join(", ", compiled));

            sink.step("Running " + agent.name() + " (" + adapter.id() + ")");
            exit = adapter.execute(ctx);
            sink.step(agent.name() + " finished with exit code " + exit);

            Path stateFile = ctx.phaseDir().resolve("state-update.json");
            if (Files.exists(stateFile)) {
                stateUpdate.putAll(Json.MAPPER.readValue(stateFile.toFile(), new TypeReference<Map<String, Object>>() { }));
            }
            if (exit == 0 && "uat-deploy".equals(phase.id())) {
                Map<String, Object> uat = UatLauncher.launch(ctx);
                if (uat == null) {
                    exit = 3;
                    error = "UAT start failed";
                } else {
                    stateUpdate.putAll(uat);
                }
            }
            artifacts = collect(ctx, outDir);
            List<String> missing = phase.outputs().stream()
                    .filter(o -> !Files.exists(run.phaseDir().resolve(o))).toList();
            if (exit == 0 && !missing.isEmpty()) {
                exit = 2;
                error = "Agent did not write: " + String.join(", ", missing);
                sink.error(error);
            }
            if (exit != 0 && error == null) {
                error = "Harness exited with code " + exit;
            }
        } catch (Exception e) {
            log.error("Run failed", e);
            sink.error(e.getMessage() == null ? e.toString() : e.getMessage());
            exit = 1;
            error = e.getMessage() == null ? e.toString() : e.getMessage();
            if (ctx != null) {
                try {
                    artifacts = collect(ctx, outDir);
                } catch (Exception ignored) {
                    // best effort
                }
            }
        }
        long duration = System.currentTimeMillis() - started;
        String status = exit == 0 ? RunResult.SUCCEEDED : RunResult.FAILED;
        RunResult result = new RunResult(status, exit, duration, sink.metrics().snapshot(), artifacts, stateUpdate, error);
        FileUtil.write(outDir.resolve("result.json"), Json.pretty(result));
        if (!spec.keepWorkspace()) {
            try {
                FileUtil.deleteRecursively(workspace);
                sink.info("Workspace cleaned up");
            } catch (Exception e) {
                sink.warn("Workspace clean-up failed: " + e.getMessage());
            }
        } else {
            sink.info("Workspace kept at " + workspace);
        }
        sink.emit(RunEvent.of("run.finished").status(status).message(error == null ? "Run " + status : error)
                .metrics(sink.metrics().snapshot()).build());
        return exit;
    }

    private void prepareWorkspace(RunContext ctx) throws Exception {
        Path ws = ctx.workspace();
        if (Files.exists(ws)) {
            FileUtil.deleteRecursively(ws);
        }
        Files.createDirectories(ws);
        sink.step("Fresh workspace " + ws);

        if (ctx.spec().inputsDir() != null) {
            FileUtil.copyTree(Path.of(ctx.spec().inputsDir()), ctx.docsDir());
        }
        Files.createDirectories(ctx.phaseDir());
        // A re-run starts the phase clean, so stale outputs never pass the output check.
        FileUtil.deleteRecursively(ctx.phaseDir());
        Files.createDirectories(ctx.phaseDir());
        List<String> inputs = FileUtil.listFiles(ctx.docsDir());
        sink.info("Inputs from earlier phases: " + (inputs.isEmpty() ? "none" : String.join(", ", inputs)));

        String persona = ctx.agent().persona();
        List<String> copied = new ArrayList<>();
        for (KnowledgeDoc doc : ctx.pack().knowledge()) {
            if (doc.personas().isEmpty() || doc.personas().contains(persona)) {
                Path source = ctx.pack().dir().resolve(doc.path());
                String name = source.getFileName().toString();
                FileUtil.write(ws.resolve("knowledge").resolve(name), ctx.substitute(FileUtil.read(source)));
                copied.add(name);
            }
        }
        sink.info("Knowledge base for " + persona + ": " + String.join(", ", copied));

        ctx.env().put("AIDLC_RUN_ID", ctx.spec().runId());
        ctx.env().put("AIDLC_WORKFLOW", ctx.key());
        ctx.env().put("AIDLC_PHASE", ctx.phase().id());
        ctx.env().put("AIDLC_AGENT", ctx.agent().id());
        ctx.env().put("OTEL_RESOURCE_ATTRIBUTES", "aidlc.run_id=" + ctx.spec().runId() + ",aidlc.workflow=" + ctx.key()
                + ",aidlc.phase=" + ctx.phase().id() + ",aidlc.agent=" + ctx.agent().id());
        Git.addAuthEnv(ctx.spec(), ctx.env());
        Git.addIdentityEnv(ctx.env());
    }

    /** Phases after SME get the repos SME chose, already on the feature branch when it exists. */
    private void cloneRepos(RunContext ctx) throws Exception {
        List<RunSpec.RepoRef> repos = ctx.spec().repos() == null ? List.of() : ctx.spec().repos();
        for (RunSpec.RepoRef repo : repos) {
            sink.metrics().toolCall();
            sink.tool("factory.git", "git clone " + repo.url() + " repos/" + repo.name(), "started");
            ProcessRunner.Result clone = Git.cloneRepo(ctx.reposDir(), ctx.env(), repo.url(), repo.name());
            if (!clone.ok()) {
                throw new IllegalStateException("git clone " + repo.url() + " failed: " + clone.tail(3));
            }
            Path dir = ctx.reposDir().resolve(repo.name());
            String branch = ctx.spec().branch();
            String base = ctx.spec().baseBranch();
            if (branch != null && Git.remoteHasBranch(dir, ctx.env(), branch)) {
                Git.git(dir, ctx.env(), "checkout", "--quiet", branch);
                sink.tool("factory.git", "repos/" + repo.name() + " on " + branch, "completed");
            } else if (base != null && !base.equals(repo.defaultBranch()) && Git.remoteHasBranch(dir, ctx.env(), base)) {
                // A story of an epic builds on the story before it: start from that branch.
                Git.git(dir, ctx.env(), "checkout", "--quiet", base);
                sink.tool("factory.git", "repos/" + repo.name() + " on " + base + " (base of " + branch + ")", "completed");
            } else {
                sink.tool("factory.git", "repos/" + repo.name() + " on " + (repo.defaultBranch() == null ? "default branch" : repo.defaultBranch()), "completed");
            }
        }
    }

    private List<String> collect(RunContext ctx, Path outDir) {
        Path target = outDir.resolve("artifacts").resolve(ctx.phase().id());
        FileUtil.deleteRecursively(target);
        FileUtil.copyTree(ctx.phaseDir(), target);
        List<String> files = new ArrayList<>();
        for (String rel : FileUtil.listFiles(target)) {
            String path = ctx.phase().id() + "/" + rel;
            files.add(path);
            sink.artifact(path);
        }
        return files;
    }

    private static void stopHarness(RunContext ctx) {
        Process process = ctx.harnessProcess();
        if (process != null && process.isAlive()) {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
            process.destroyForcibly();
        }
    }
}
