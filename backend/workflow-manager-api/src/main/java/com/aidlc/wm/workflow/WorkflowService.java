package com.aidlc.wm.workflow;

import com.aidlc.core.FileUtil;
import com.aidlc.core.Json;
import com.aidlc.core.pack.PackModel.Phase;
import com.aidlc.wm.api.ApiException;
import com.aidlc.wm.jira.JiraClient;
import com.aidlc.wm.pack.PackService;
import com.aidlc.wm.workflow.Workflow.PhaseState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The lifecycle rules: which phase is open, who may run and approve it, and what an approval unlocks.
 * All changes go through here (one lock), so the stored workflow is always consistent.
 */
@Service
public class WorkflowService {

    private static final Logger log = LoggerFactory.getLogger(WorkflowService.class);

    /** A non-blank string value from agent JSON, or null ("null" included, as older runs stored it). */
    private static String text(Object value) {
        if (value == null) {
            return null;
        }
        String s = value.toString().trim();
        return s.isEmpty() || s.equals("null") ? null : s;
    }

    private final WorkflowStore store;
    private final PackService packs;
    private final JiraClient jira;

    public WorkflowService(WorkflowStore store, PackService packs, JiraClient jira) {
        this.store = store;
        this.packs = packs;
        this.jira = jira;
    }

    public static String now() {
        return Instant.now().toString();
    }

    public List<Workflow> list() {
        List<Workflow> all = store.all();
        for (Workflow wf : all) {
            if (wf.requirement != null && wf.requirement.length() > 400) {
                wf.requirement = wf.requirement.substring(0, 400) + " …";
            }
        }
        return all;
    }

    public Workflow get(String key) {
        Workflow wf = store.load(key);
        if (wf == null) {
            throw ApiException.notFound("No workflow " + key);
        }
        return wf;
    }

    public synchronized Workflow create(String jiraKey, String title, String requirement, String persona) {
        String key = jiraKey == null ? "" : jiraKey.trim().toUpperCase();
        if (!JiraClient.validKey(key)) {
            throw ApiException.badRequest("Use a Jira key like DEMO-101");
        }
        if (store.exists(key)) {
            throw ApiException.conflict("Workflow " + key + " already exists");
        }
        Workflow wf = new Workflow();
        wf.key = key;
        wf.createdAt = now();
        wf.updatedAt = wf.createdAt;
        wf.createdBy = persona;
        if (jira.configured()) {
            Map<String, Object> issue = jira.issue(key);
            wf.title = String.valueOf(issue.get("title"));
            wf.jiraUrl = (String) issue.get("url");
            wf.source = "jira";
            String description = String.valueOf(issue.getOrDefault("description", ""));
            wf.requirement = "# " + key + ": " + wf.title + "\n\n" + description.trim()
                    + (requirement == null || requirement.isBlank() ? "" : "\n\n## Notes from the Team Lead\n\n" + requirement.trim())
                    + "\n\nJira: " + wf.jiraUrl + "\n";
        } else {
            if (requirement == null || requirement.isBlank()) {
                throw ApiException.badRequest("Jira is not configured. Add the requirement text to create the workflow in demo mode.");
            }
            wf.title = title == null || title.isBlank() ? key : title.trim();
            wf.source = "demo";
            String req = requirement.trim();
            wf.requirement = req.startsWith("#") ? req + "\n" : "# " + key + ": " + wf.title + "\n\n" + req + "\n";
        }
        for (Phase phase : packs.pack().phases()) {
            PhaseState ps = new PhaseState();
            ps.id = phase.id();
            ps.title = phase.title();
            ps.group = phase.group();
            ps.persona = phase.persona();
            ps.approver = phase.approver();
            ps.agents = new ArrayList<>(phase.agents() == null ? List.of() : phase.agents());
            wf.phases.add(ps);
        }
        PhaseState requirementPhase = wf.phases.get(0);
        requirementPhase.status = PhaseState.APPROVED;
        requirementPhase.completedAt = wf.createdAt;
        requirementPhase.approvedBy = "product-owner";
        requirementPhase.approvedAt = wf.createdAt;
        requirementPhase.summary = "jira".equals(wf.source) ? "Story written in Jira" : "Story entered in demo mode";
        requirementPhase.artifacts.add("requirement.md");
        PhaseState next = wf.phases.get(1);
        next.status = PhaseState.READY;
        wf.currentPhase = next.id;
        wf.state.put("key", key);
        wf.state.put("title", wf.title);
        history(wf, "product-owner", "created", "requirement",
                ("jira".equals(wf.source) ? "Story " : "Demo story ") + key + " – " + wf.title);
        history(wf, persona, "opened", next.id, "Workflow started by " + persona);
        FileUtil.write(store.docsDir(key).resolve("requirement.md"), wf.requirement);
        writeStateFile(wf);
        store.save(wf);
        return wf;
    }

    /** Checks before a run; returns the workflow and phase. */
    public synchronized PhaseState startRun(String key, String phaseId, String agentId, String persona, String runId) {
        Workflow wf = get(key);
        PhaseState ps = phase(wf, phaseId);
        if (!ps.agents.contains(agentId)) {
            throw ApiException.badRequest("Agent " + agentId + " does not belong to phase " + phaseId);
        }
        if (persona != null && !persona.equals(ps.persona)) {
            throw ApiException.forbidden("Only the " + ps.persona + " persona runs " + ps.title + " (you are " + persona + ")");
        }
        if (!List.of(PhaseState.READY, PhaseState.CHANGES_REQUESTED, PhaseState.FAILED, PhaseState.AWAITING_APPROVAL)
                .contains(ps.status)) {
            throw ApiException.conflict(ps.title + " is " + ps.status + "; it cannot be run now");
        }
        ps.status = PhaseState.RUNNING;
        ps.startedAt = now();
        ps.completedAt = null;
        ps.runs.add(runId);
        wf.currentPhase = ps.id;
        history(wf, persona, "run_started", phaseId, agentId + " started (run " + runId + ")");
        touch(wf);
        return ps;
    }

    /** Called when the Factory CLI exits. */
    public synchronized void finishRun(String key, String phaseId, String runId, String status, String agent, String harness,
                                       Map<String, Object> stateUpdate, Path artifactsOut, String error) {
        Workflow wf = store.load(key);
        if (wf == null) {
            return;
        }
        PhaseState ps = phase(wf, phaseId);
        boolean latest = !ps.runs.isEmpty() && ps.runs.get(ps.runs.size() - 1).equals(runId);
        if (!latest) {
            return;
        }
        Path phaseDocs = store.docsDir(key).resolve(phaseId);
        if (artifactsOut != null && Files.isDirectory(artifactsOut)) {
            FileUtil.deleteRecursively(phaseDocs);
            FileUtil.copyTree(artifactsOut, phaseDocs);
        }
        ps.artifacts = FileUtil.listFiles(phaseDocs).stream().map(f -> phaseId + "/" + f).toList();
        ps.completedAt = now();
        switch (status) {
            case "succeeded" -> {
                ps.status = PhaseState.AWAITING_APPROVAL;
                applyState(wf, ps, stateUpdate);
                history(wf, "agent", "run_succeeded", phaseId, agent + " finished – waiting for " + ps.approver + " approval");
                jira.commentAsync(key, "[AIDLC] " + ps.title + ": " + agent + " finished via " + harness
                        + (ps.summary == null ? "" : ". " + ps.summary) + ". Artifacts: " + String.join(", ", ps.artifacts)
                        + ". Waiting for " + ps.approver + " approval.");
            }
            case "cancelled" -> {
                ps.status = PhaseState.READY;
                history(wf, "agent", "run_cancelled", phaseId, agent + " was cancelled");
            }
            default -> {
                ps.status = PhaseState.FAILED;
                history(wf, "agent", "run_failed", phaseId, agent + " failed: " + (error == null ? "unknown error" : error));
                jira.commentAsync(key, "[AIDLC] " + ps.title + ": " + agent + " failed via " + harness + ": " + error);
            }
        }
        writeStateFile(wf);
        touch(wf);
    }

    /** Why a decision cannot be taken now, in words for the person who clicked. */
    private static String notAwaiting(PhaseState ps) {
        return switch (ps.status) {
            case PhaseState.APPROVED -> ps.title + " was already approved"
                    + (ps.approvedBy != null ? " by " + ps.approvedBy : "") + ". This page was out of date and is now refreshed.";
            case PhaseState.RUNNING -> ps.title + " has an agent running. Decide once the run has finished.";
            default -> ps.title + " has no finished run waiting for a decision (it is " + ps.status.replace('_', ' ') + ").";
        };
    }

    public synchronized Workflow approve(String key, String phaseId, String persona, String comment) {
        Workflow wf = get(key);
        PhaseState ps = phase(wf, phaseId);
        checkApprover(ps, persona);
        if (!PhaseState.AWAITING_APPROVAL.equals(ps.status)) {
            throw ApiException.conflict(notAwaiting(ps));
        }
        ps.status = PhaseState.APPROVED;
        ps.approvedBy = persona;
        ps.approvedAt = now();
        ps.feedback.add(feedback(persona, "approve", comment));
        history(wf, persona, "approved", phaseId, comment == null || comment.isBlank() ? "Approved" : comment);

        int index = wf.phases.indexOf(ps);
        PhaseState next = index + 1 < wf.phases.size() ? wf.phases.get(index + 1) : null;
        if (next == null || next.agents.isEmpty()) {
            if (next != null) {
                next.status = PhaseState.APPROVED;
                next.completedAt = now();
                next.approvedBy = persona;
                next.approvedAt = next.completedAt;
                next.summary = "Ready to deploy to production";
                wf.currentPhase = next.id;
            }
            wf.status = Workflow.COMPLETED;
            history(wf, persona, "completed", next == null ? phaseId : next.id, "Story is ready to deploy");
        } else {
            if (PhaseState.LOCKED.equals(next.status)) {
                next.status = PhaseState.READY;
            }
            wf.currentPhase = next.id;
            history(wf, persona, "opened", next.id, next.title + " is ready for " + next.persona);
        }
        jira.commentAsync(key, "[AIDLC] " + ps.title + " approved by " + persona
                + (comment == null || comment.isBlank() ? "" : ": " + comment)
                + (Workflow.COMPLETED.equals(wf.status) ? ". The story is ready to deploy." : ". Next: " + next.title + "."));
        writeStateFile(wf);
        touch(wf);
        return wf;
    }

    public synchronized Workflow requestChanges(String key, String phaseId, String persona, String comment) {
        if (comment == null || comment.isBlank()) {
            throw ApiException.badRequest("Say what should change");
        }
        Workflow wf = get(key);
        PhaseState ps = phase(wf, phaseId);
        checkApprover(ps, persona);
        if (!PhaseState.AWAITING_APPROVAL.equals(ps.status)) {
            throw ApiException.conflict(notAwaiting(ps));
        }
        ps.status = PhaseState.CHANGES_REQUESTED;
        ps.feedback.add(feedback(persona, "changes", comment));
        history(wf, persona, "changes_requested", phaseId, comment);
        jira.commentAsync(key, "[AIDLC] " + ps.title + ": changes requested by " + persona + ": " + comment);
        touch(wf);
        return wf;
    }

    /** Feedback the next run of a phase must address. */
    public List<String> openFeedback(Workflow wf, PhaseState ps) {
        return ps.feedback.stream().filter(f -> "changes".equals(f.type)).map(f -> f.by + ": " + f.comment).toList();
    }

    public Path docsDir(String key) {
        return store.docsDir(key);
    }

    /** Runs left "running" by a previous process cannot finish any more. */
    public synchronized void failOrphanedRun(String key, String phaseId, String runId) {
        finishRun(key, phaseId, runId, "failed", "agent", "?", Map.of(), null, "Workflow Manager restarted during the run");
    }

    // ---- internals ------------------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private void applyState(Workflow wf, PhaseState ps, Map<String, Object> update) {
        if (update == null) {
            return;
        }
        Object summary = update.get("summary");
        if (summary != null) {
            ps.summary = summary.toString();
        }
        Object repos = update.get("repos");
        if (repos instanceof List<?> list && !list.isEmpty()) {
            // Agents often report only the fields they changed (e.g. name + branch): merge by name and
            // keep what the update leaves out, so a later phase can still clone the repo.
            Map<String, Workflow.Repo> known = new LinkedHashMap<>();
            wf.repos.forEach(r -> known.put(r.name, r));
            List<Workflow.Repo> merged = new java.util.ArrayList<>();
            for (Object o : list) {
                if (!(o instanceof Map<?, ?> m) || text(m.get("name")) == null) {
                    continue;
                }
                Workflow.Repo repo = known.getOrDefault(text(m.get("name")), new Workflow.Repo());
                repo.name = text(m.get("name"));
                if (text(m.get("url")) != null) {
                    repo.url = text(m.get("url"));
                }
                if (text(m.get("defaultBranch")) != null) {
                    repo.defaultBranch = text(m.get("defaultBranch"));
                } else if (repo.defaultBranch == null) {
                    repo.defaultBranch = text(m.get("baseBranch")) != null ? text(m.get("baseBranch")) : "main";
                }
                if (text(m.get("branch")) != null) {
                    repo.branch = text(m.get("branch"));
                }
                if (repo.url == null) {
                    log.warn("Repo {} reported by {} has no URL and is not in the catalog of this workflow", repo.name, ps.id);
                    continue;
                }
                merged.add(repo);
            }
            if (!merged.isEmpty()) {
                wf.repos.clear();
                wf.repos.addAll(merged);
            }
        }
        for (Map.Entry<String, Object> e : update.entrySet()) {
            if (!e.getKey().equals("repos") && !e.getKey().equals("summary")) {
                wf.state.put(e.getKey(), e.getValue());
            }
        }
        Object branch = update.get("branch");
        if (branch != null) {
            wf.repos.forEach(r -> r.branch = branch.toString());
        }
        wf.state.put(ps.id + ".summary", ps.summary);
    }

    private void writeStateFile(Workflow wf) {
        Map<String, Object> state = new LinkedHashMap<>(wf.state);
        state.put("key", wf.key);
        state.put("title", wf.title);
        state.put("currentPhase", wf.currentPhase);
        state.put("repos", wf.repos);
        Map<String, String> phases = new LinkedHashMap<>();
        wf.phases.forEach(p -> phases.put(p.id, p.status));
        state.put("phases", phases);
        FileUtil.write(store.docsDir(wf.key).resolve("state.json"), Json.pretty(state));
    }

    private void touch(Workflow wf) {
        wf.updatedAt = now();
        store.save(wf);
    }

    private static PhaseState phase(Workflow wf, String phaseId) {
        PhaseState ps = wf.phase(phaseId);
        if (ps == null) {
            throw ApiException.notFound("No phase " + phaseId);
        }
        return ps;
    }

    private static void checkApprover(PhaseState ps, String persona) {
        if (persona == null || !persona.equals(ps.approver)) {
            throw ApiException.forbidden("Only the " + ps.approver + " persona approves " + ps.title
                    + (persona == null ? "" : " (you are " + persona + ")"));
        }
    }

    private static Workflow.Feedback feedback(String by, String type, String comment) {
        Workflow.Feedback f = new Workflow.Feedback();
        f.by = by;
        f.type = type;
        f.comment = comment == null ? "" : comment;
        f.at = now();
        return f;
    }

    private static void history(Workflow wf, String persona, String action, String phase, String detail) {
        Workflow.HistoryEntry h = new Workflow.HistoryEntry();
        h.at = now();
        h.persona = persona;
        h.action = action;
        h.phase = phase;
        h.detail = detail;
        wf.history.add(h);
    }
}
