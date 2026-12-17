package com.aidlc.cli.harness;

import com.aidlc.cli.ProcessRunner;
import com.aidlc.cli.RunContext;
import com.aidlc.core.FileUtil;
import com.aidlc.core.Json;
import com.aidlc.core.pack.PackModel.RuleDef;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Base for harnesses that run as an external CLI printing JSON lines. */
public abstract class CliHarnessAdapter implements HarnessAdapter {

    /** Hard stop for one agent run. */
    protected static final long TIMEOUT_MINUTES = 60;

    /**
     * How long a harness may stay alive after it reported its final result. Some CLIs (notably
     * cursor-agent in print mode) print the result and then never exit; after this grace the
     * run is finished for them.
     */
    static final long EXIT_GRACE_SECONDS = 20;

    private volatile Process process;
    /** Exit code taken from the final result event, once one arrived; -1 until then. */
    private volatile int resultExit = -1;
    private volatile boolean stoppedAfterResult;

    protected abstract List<String> command(RunContext ctx);

    /** Map one parsed JSON line from the harness to run events. */
    protected abstract void onJson(RunContext ctx, JsonNode node);

    /** Lines that are not JSON (banners, plain text output). */
    protected void onText(RunContext ctx, String line) {
        if (!line.isBlank()) {
            ctx.sink().text(line);
        }
    }

    @Override
    public int execute(RunContext ctx) throws Exception {
        List<String> command = command(ctx);
        ctx.sink().info("$ " + String.join(" ", command));
        Map<String, String> env = ctx.env();
        Process process = ProcessRunner.start(command, ctx.workspace(), env, false);
        this.process = process;
        ctx.harnessProcess(process);
        Thread stderr = Thread.ofVirtual().start(() -> {
            try (var reader = new java.io.BufferedReader(new java.io.InputStreamReader(
                    process.getErrorStream(), java.nio.charset.StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (!line.isBlank()) {
                        ctx.sink().emit(com.aidlc.core.run.RunEvent.of("log").level("info")
                                .message("[" + id() + "] " + line).build());
                    }
                }
            } catch (Exception ignored) {
                // process ended
            }
        });
        ProcessRunner.pump(process, line -> handle(ctx, line));
        if (!process.waitFor(TIMEOUT_MINUTES, TimeUnit.MINUTES)) {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
            process.destroyForcibly();
            ctx.sink().error("Harness timed out after " + TIMEOUT_MINUTES + " minutes");
            return 124;
        }
        stderr.join(3000);
        onEnd(ctx);
        ctx.sink().usage();
        // A harness we stopped after its final result ended with a kill code: report the result's outcome.
        return stoppedAfterResult ? resultExit : process.exitValue();
    }

    /** Grace after the final result before the process is stopped (overridable for tests). */
    protected long exitGraceMillis() {
        return EXIT_GRACE_SECONDS * 1000;
    }

    /**
     * Adapters call this on the harness's final result event. If the process has not exited
     * {@link #EXIT_GRACE_SECONDS} later, it is stopped and the run ends with {@code error ? 1 : 0}.
     */
    protected void resultReceived(RunContext ctx, boolean error) {
        if (resultExit != -1) {
            return;
        }
        resultExit = error ? 1 : 0;
        Process p = this.process;
        if (p == null) {
            return;
        }
        Thread.ofVirtual().start(() -> {
            try {
                if (p.waitFor(exitGraceMillis(), TimeUnit.MILLISECONDS)) {
                    return; // exited on its own
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            stoppedAfterResult = true;
            ctx.sink().info("[" + id() + "] reported its result but did not exit within " + EXIT_GRACE_SECONDS
                    + " s; stopping it and finishing the run.");
            p.descendants().forEach(ProcessHandle::destroyForcibly);
            p.destroyForcibly();
        });
    }

    /** Called once the harness's output has ended: flush anything buffered. */
    protected void onEnd(RunContext ctx) {
    }

    private void handle(RunContext ctx, String line) {
        String trimmed = line.trim();
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            try {
                onJson(ctx, Json.MAPPER.readTree(trimmed));
                return;
            } catch (Exception e) {
                // not JSON after all
            }
        }
        onText(ctx, line);
    }

    // ---- shared compile helpers --------------------------------------------------------------------

    /** Rules as plain markdown in .aidlc/rules/ (any harness can be pointed at them). */
    protected List<String> writePlainRules(RunContext ctx) {
        List<String> written = new ArrayList<>();
        for (RuleDef rule : ctx.pack().rulesFor(ctx.agent())) {
            StringBuilder md = new StringBuilder("# ").append(rule.title()).append("\n\n");
            if ("globs".equals(rule.applies()) && !rule.globs().isEmpty()) {
                md.append("_Applies to files matching: ").append(String.join(", ", rule.globs())).append("_\n\n");
            }
            md.append(ctx.substitute(rule.body()).trim()).append("\n");
            String rel = ".aidlc/rules/" + rule.id() + ".md";
            FileUtil.write(ctx.workspace().resolve(rel), md.toString());
            written.add(rel);
        }
        return written;
    }

    /**
     * Writes the agent's skills in the Agent Skills layout the harness loads natively:
     * {@code <dir>/<id>/SKILL.md} with {@code name} (= the folder name) and {@code description}.
     * The description is quoted so a colon in it cannot break the YAML front matter.
     */
    protected List<String> writeSkills(RunContext ctx, String dir) {
        List<String> written = new ArrayList<>();
        for (com.aidlc.core.pack.PackModel.SkillDef skill : ctx.pack().skillsFor(ctx.agent())) {
            String description = skill.description() == null ? skill.id() : skill.description().replaceAll("\\s+", " ").trim();
            String rel = dir + "/" + skill.id() + "/SKILL.md";
            FileUtil.write(ctx.workspace().resolve(rel), "---\nname: " + skill.id() + "\ndescription: "
                    + yamlQuote(description) + "\n---\n\n" + ctx.substitute(skill.body()).trim() + "\n");
            written.add(rel);
        }
        return written;
    }

    /** A double-quoted YAML scalar (JSON string syntax is valid YAML). */
    protected static String yamlQuote(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    /** Harmless commands every agent may run, on top of what its capabilities list. */
    private static final List<String> BASELINE = List.of("pwd", "echo", "mkdir", "head", "tail", "wc", "sort", "cd");

    /** Bash allow-list derived from the agent's neutral capabilities. */
    protected List<String> allowedCommands(RunContext ctx) {
        java.util.LinkedHashSet<String> commands = new java.util.LinkedHashSet<>(ctx.agent().capabilities().bash());
        commands.addAll(BASELINE);
        return List.copyOf(commands);
    }

    protected static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? null : value.isTextual() ? value.asText() : value.toString();
    }

    /** Short, human readable summary of a tool's input. */
    protected static String summarize(JsonNode input) {
        if (input == null || input.isNull()) {
            return null;
        }
        for (String field : List.of("command", "cmd", "filePath", "file_path", "path", "pattern", "url", "description")) {
            if (input.hasNonNull(field)) {
                return input.get(field).asText();
            }
        }
        return input.toString();
    }
}
