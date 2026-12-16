package com.aidlc.cli;

import com.aidlc.core.pack.Pack;
import com.aidlc.core.pack.PackModel.AgentDef;
import com.aidlc.core.pack.PackModel.Phase;
import com.aidlc.core.run.RunSpec;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** Everything about the run in progress. */
public final class RunContext {

    /** The one message every harness gets; the real task is in .aidlc/task.md. */
    public static final String KICKOFF = "Read .aidlc/task.md and complete the task it describes. "
            + "You run unattended: do not ask questions, write assumptions and open questions to your phase folder.";

    private final RunSpec spec;
    private final Pack pack;
    private final AgentDef agent;
    private final Phase phase;
    private final Path workspace;
    private final EventSink sink;
    private final Map<String, String> env = new LinkedHashMap<>();
    private volatile Process harnessProcess;

    public RunContext(RunSpec spec, Pack pack, AgentDef agent, Phase phase, Path workspace, EventSink sink) {
        this.spec = spec;
        this.pack = pack;
        this.agent = agent;
        this.phase = phase;
        this.workspace = workspace;
        this.sink = sink;
    }

    public RunSpec spec() {
        return spec;
    }

    public Pack pack() {
        return pack;
    }

    public AgentDef agent() {
        return agent;
    }

    public Phase phase() {
        return phase;
    }

    public Path workspace() {
        return workspace;
    }

    public EventSink sink() {
        return sink;
    }

    public String key() {
        return spec.workflowKey();
    }

    /** aidlc-docs/{key} inside the workspace. */
    public Path docsDir() {
        return workspace.resolve("aidlc-docs").resolve(key());
    }

    /** aidlc-docs/{key}/{phase} inside the workspace: where this agent writes. */
    public Path phaseDir() {
        return docsDir().resolve(phase.id());
    }

    public Path reposDir() {
        return workspace.resolve("repos");
    }

    /** Extra environment for git and the harness (auth, observability tags). */
    public Map<String, String> env() {
        return env;
    }

    public String substitute(String text) {
        return pack.substitute(text, key());
    }

    public Process harnessProcess() {
        return harnessProcess;
    }

    public void harnessProcess(Process process) {
        this.harnessProcess = process;
    }
}
