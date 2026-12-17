package com.aidlc.wm.workflow;

import com.aidlc.core.FileUtil;
import com.aidlc.core.Json;
import com.aidlc.core.pack.PackModel.EpicFlow;
import com.aidlc.core.pack.PackModel.Phase;
import com.aidlc.wm.api.ApiException;
import com.aidlc.wm.jira.JiraClient;
import com.aidlc.wm.team.TeamMember;
import com.aidlc.wm.team.TeamService;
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
    private final TeamService team;

    public WorkflowService(WorkflowStore store, PackService packs, JiraClient jira, TeamService team) {
        this.store = store;
        this.packs = packs;
        this.jira = jira;
        this.team = team;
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
            fillStoryRefs(wf);
            syncPhaseFlags(wf);
        }
        return all;
    }

    /** Phase flags follow the pack, so workflows saved before a flag existed pick it up. */
    private void syncPhaseFlags(Workflow wf) {
        for (PhaseState ps : wf.phases) {
            packs.pack().phase(ps.id).ifPresent(p -> ps.manualApproval = p.manualApproval());
        }
    }

    public Workflow get(String key) {
        Workflow wf = store.load(key);
        if (wf == null) {
            throw ApiException.notFound("No workflow " + key);
        }
        fillStoryRefs(wf);
        syncPhaseFlags(wf);
        return wf;
    }

    public Workflow create(String jiraKey, String title, String requirement, String persona) {
        return create(jiraKey, title, requirement, persona, Workflow.TYPE_STORY);
    }

    /** The first PROJECT-n key with no workflow yet, for stories created in demo mode. */
    public synchronized String nextFreeKey(String project) {
        int n = 1;
        while (store.exists(project + "-" + n)) {
            n++;
        }
        return project + "-" + n;
    }

    public synchronized Workflow create(String jiraKey, String title, String requirement, String persona, String type) {
        boolean epic = Workflow.TYPE_EPIC.equalsIgnoreCase(type == null ? "" : type.trim());
        boolean typeGiven = type != null && !type.isBlank();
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
        wf.type = epic ? Workflow.TYPE_EPIC : Workflow.TYPE_STORY;
        if (jira.configured()) {
            Map<String, Object> issue = jira.issue(key);
            if (!typeGiven && "epic".equalsIgnoreCase(String.valueOf(issue.get("type")).trim())) {
                epic = true; // an Epic in Jira is split into stories unless the caller chose otherwise
            }
            wf.type = epic ? Workflow.TYPE_EPIC : Workflow.TYPE_STORY;
            wf.title = String.valueOf(issue.get("title"));
            wf.jiraUrl = (String) issue.get("url");
            wf.source = "jira";
            String description = String.valueOf(issue.getOrDefault("description", ""));
            wf.requirement = "# " + key + ": " + wf.title + "\n\n" + description.trim()
                    + (requirement == null || requirement.isBlank() ? "" : "\n\n## Notes from the Architect\n\n" + requirement.trim())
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
        EpicFlow flow = packs.pack().epicFlow();
        for (Phase phase : packs.pack().phases()) {
            if (epic && !flow.phases().contains(phase.id())) {
                continue;
            }
            if (phase.conditional()) {
                continue; // added later, if an earlier agent says it is needed
            }
            wf.phases.add(phaseState(phase));
        }
        if (epic) {
            PhaseState stories = new PhaseState();
            stories.id = Workflow.STORIES_PHASE;
            stories.title = "Stories";
            stories.group = "Delivery";
            stories.persona = "developer";
            stories.approver = "developer";
            stories.summary = "The architect's breakdown becomes stories when " + flow.splitAfter() + " is approved";
            wf.phases.add(stories);
        }
        PhaseState requirementPhase = wf.phases.get(0);
        requirementPhase.status = PhaseState.APPROVED;
        requirementPhase.completedAt = wf.createdAt;
        requirementPhase.approvedBy = "product-owner";
        requirementPhase.approvedAt = wf.createdAt;
        String what = epic ? "Epic" : "Story";
        requirementPhase.summary = "jira".equals(wf.source) ? what + " written in Jira" : what + " entered in demo mode";
        requirementPhase.artifacts.add("requirement.md");
        PhaseState next = wf.phases.get(1);
        next.status = PhaseState.READY;
        wf.currentPhase = next.id;
        wf.state.put("key", key);
        wf.state.put("title", wf.title);
        wf.state.put("type", wf.type);
        history(wf, "product-owner", "created", "requirement",
                ("jira".equals(wf.source) ? what + " " : "Demo " + what.toLowerCase() + " ") + key + " – " + wf.title);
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
        if (persona != null && !canonical(persona).equals(canonical(ps.persona))) {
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
                String missing = wf.isEpic() && phaseId.equals(packs.pack().epicFlow().splitAfter())
                        ? storyProblem(readStories(wf)) : null;
                if (missing != null) {
                    ps.status = PhaseState.FAILED;
                    history(wf, "agent", "run_failed", phaseId, agent + " finished without a usable story breakdown: " + missing);
                    break;
                }
                ps.status = PhaseState.AWAITING_APPROVAL;
                applyState(wf, ps, stateUpdate);
                history(wf, "agent", "run_succeeded", phaseId, agent + " finished – waiting for " + ps.approver + " approval");
                comment(wf, "[AIDLC] " + ps.title + ": " + agent + " finished via " + harness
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
                comment(wf, "[AIDLC] " + ps.title + ": " + agent + " failed via " + harness + ": " + error);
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

    /**
     * Approves a {@code manualApproval} phase without running its agent: for UAT, QA or a release
     * done outside the factory. Only the phase's approver can, and only while the phase is open.
     */
    public synchronized Workflow approveWithoutRun(String key, String phaseId, String persona, String comment) {
        Workflow wf = get(key);
        PhaseState ps = phase(wf, phaseId);
        if (!ps.manualApproval) {
            throw ApiException.badRequest(ps.title + " must be run by its agent; it cannot be approved without a run.");
        }
        checkApprover(ps, persona);
        if (!List.of(PhaseState.READY, PhaseState.FAILED, PhaseState.CHANGES_REQUESTED, PhaseState.AWAITING_APPROVAL)
                .contains(ps.status)) {
            throw ApiException.conflict(PhaseState.APPROVED.equals(ps.status) ? ps.title + " is already approved."
                    : ps.title + " is " + ps.status.replace('_', ' ') + "; it can be approved once it is open.");
        }
        String note = comment == null || comment.isBlank() ? null : comment.trim();
        if (!PhaseState.AWAITING_APPROVAL.equals(ps.status)) {
            ps.status = PhaseState.AWAITING_APPROVAL;
            ps.completedAt = now();
            ps.summary = "Approved without running the agent" + (note == null ? "" : ": " + note);
            history(wf, persona, "approved_without_run", phaseId, ps.title + " approved without running the agent");
        }
        return approve(wf, ps, persona, note == null ? "Approved without running the agent" : note);
    }

    public synchronized Workflow approve(String key, String phaseId, String persona, String comment) {
        Workflow wf = get(key);
        return approve(wf, phase(wf, phaseId), persona, comment);
    }

    private Workflow approve(Workflow wf, PhaseState ps, String persona, String comment) {
        String phaseId = ps.id;
        checkApprover(ps, persona);
        if (!PhaseState.AWAITING_APPROVAL.equals(ps.status)) {
            throw ApiException.conflict(notAwaiting(ps));
        }
        ps.status = PhaseState.APPROVED;
        ps.approvedBy = persona;
        ps.approvedAt = now();
        ps.feedback.add(feedback(persona, "approve", comment));
        history(wf, persona, "approved", phaseId, comment == null || comment.isBlank() ? "Approved" : comment);
        addConditionalPhases(wf, ps, persona);

        if (wf.isEpic() && phaseId.equals(packs.pack().epicFlow().splitAfter())) {
            List<Map<String, Object>> breakdown = readStories(wf);
            String problem = storyProblem(breakdown);
            if (problem != null) {
                // Undo the approval: nothing to split.
                ps.status = PhaseState.AWAITING_APPROVAL;
                ps.approvedBy = null;
                ps.approvedAt = null;
                ps.feedback.remove(ps.feedback.size() - 1);
                wf.history.remove(wf.history.size() - 1);
                throw ApiException.conflict("Cannot split the epic: " + problem + " Request changes and ask the architect for the story breakdown.");
            }
            splitEpic(wf, breakdown, persona);
            writeStateFile(wf);
            touch(wf);
            return wf;
        }

        if (!wf.isEpic() && wf.parentKey == null && wf.assignee == null
                && phaseId.equals(packs.pack().epicFlow().splitAfter())) {
            assign(wf, openLoad(), "auto");
        }

        boolean wasCompleted = Workflow.COMPLETED.equals(wf.status);
        int index = wf.phases.indexOf(ps);
        PhaseState next = index + 1 < wf.phases.size() ? wf.phases.get(index + 1) : null;
        PhaseState last = ps;
        // An agentless gate nobody approves by hand (no manualApproval) passes on its own.
        if (next != null && next.agents.isEmpty() && !next.placeholder && !next.manualApproval) {
            next.status = PhaseState.APPROVED;
            next.completedAt = now();
            next.approvedBy = persona;
            next.approvedAt = next.completedAt;
            next.summary = "Ready to deploy to production";
            wf.currentPhase = next.id;
            last = next;
            int i = wf.phases.indexOf(next);
            next = i + 1 < wf.phases.size() ? wf.phases.get(i + 1) : null;
        }
        boolean nowReady = !wasCompleted && onlyPlaceholdersAfter(wf, wf.phases.indexOf(last));
        if (nowReady) {
            wf.status = Workflow.COMPLETED;
            wf.currentPhase = last.id;
            history(wf, persona, "completed", last.id, "Story is ready to deploy");
        }
        // Open the next phase, unless it is a placeholder nobody can act on.
        PhaseState opened = null;
        if (next != null && (!next.placeholder || next.manualApproval)) {
            if (PhaseState.LOCKED.equals(next.status)) {
                next.status = PhaseState.READY;
            }
            wf.currentPhase = next.id;
            opened = next;
            history(wf, persona, "opened", next.id, next.title + " is ready for " + next.persona);
        }
        String outcome;
        if (ps.placeholder) {
            outcome = ". " + ps.title + " confirmed.";
        } else if (nowReady) {
            outcome = ". The story is ready to deploy." + (opened == null ? "" : " Next: " + opened.title + ".");
        } else {
            outcome = opened == null ? "." : ". Next: " + opened.title + ".";
        }
        comment(wf, "[AIDLC] " + ps.title + " approved by " + persona
                + (comment == null || comment.isBlank() ? "" : ": " + comment) + outcome);
        writeStateFile(wf);
        touch(wf);
        if (nowReady && wf.parentKey != null) {
            storyCompleted(wf, persona);
        }
        return wf;
    }

    /** True when every phase after {@code index} is a placeholder (or there is none). */
    private static boolean onlyPlaceholdersAfter(Workflow wf, int index) {
        for (int i = index + 1; i < wf.phases.size(); i++) {
            if (!wf.phases.get(i).placeholder) {
                return false;
            }
        }
        return true;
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
        comment(wf, "[AIDLC] " + ps.title + ": changes requested by " + persona + ": " + comment);
        touch(wf);
        return wf;
    }

    /** Hands a story to another team member, or to nobody when email is blank. */
    public synchronized Workflow reassign(String key, String email, String persona) {
        Workflow wf = get(key);
        if (wf.isEpic()) {
            throw ApiException.badRequest("Assign the epic's stories, not the epic");
        }
        Workflow.Assignee before = wf.assignee;
        if (email == null || email.isBlank()) {
            wf.assignee = null;
            history(wf, persona, "unassigned", wf.currentPhase, before == null ? "Unassigned" : "Unassigned from " + before.name);
        } else {
            TeamMember m = team.byEmail(email)
                    .orElseThrow(() -> ApiException.badRequest(email + " is not on the Team page"));
            wf.assignee = assignee(m, persona);
            history(wf, persona, "assigned", wf.currentPhase, "Assigned to " + m.name
                    + (before == null ? "" : " (was " + before.name + ")"));
            comment(wf, "[AIDLC] " + wf.key + " assigned to " + m.name + " by " + persona + ".");
        }
        touch(wf);
        fillStoryRefs(wf);
        return wf;
    }

    /** Open stories per assignee email: what a new story is balanced against. */
    private Map<String, Integer> openLoad() {
        Map<String, Integer> load = new java.util.HashMap<>();
        for (Workflow w : store.all()) {
            if (w.assignee != null && w.assignee.email != null && !Workflow.COMPLETED.equals(w.status)) {
                load.merge(w.assignee.email, 1, Integer::sum);
            }
        }
        return load;
    }

    /** Picks the least busy active developer from the Team; leaves the story unassigned if there is none. */
    private void assign(Workflow wf, Map<String, Integer> load, String by) {
        java.util.Optional<TeamMember> pick = team.pickDeveloper(load);
        if (pick.isEmpty()) {
            history(wf, "factory", "unassigned", wf.currentPhase,
                    "No active developer on the Team page, so nobody was assigned. Add developers and assign the story.");
            return;
        }
        TeamMember m = pick.get();
        wf.assignee = assignee(m, by);
        load.merge(m.email, 1, Integer::sum);
        history(wf, "factory", "assigned", wf.currentPhase, "Assigned to " + m.name + " (" + (load.get(m.email) - 1)
                + " other open " + (load.get(m.email) == 2 ? "story" : "stories") + ")");
        comment(wf, "[AIDLC] " + wf.key + " assigned to " + m.name + ".");
    }

    private static Workflow.Assignee assignee(TeamMember m, String by) {
        Workflow.Assignee a = new Workflow.Assignee();
        a.name = m.name;
        a.email = m.email;
        a.assignedAt = now();
        a.assignedBy = by;
        return a;
    }

    /**
     * Phases with {@code when: <fact>} that follow {@code approved} in the lifecycle are added now if
     * an agent set the fact to true (the SME sets uiChange), and noted as skipped otherwise.
     */
    private void addConditionalPhases(Workflow wf, PhaseState approved, String persona) {
        List<Phase> all = packs.pack().phases();
        int at = -1;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id().equals(approved.id)) {
                at = i;
            }
        }
        if (at < 0) {
            return;
        }
        int insertAt = wf.phases.indexOf(approved) + 1;
        EpicFlow flow = packs.pack().epicFlow();
        for (int i = at + 1; i < all.size() && all.get(i).conditional(); i++) {
            Phase c = all.get(i);
            if (wf.phase(c.id()) != null || (wf.isEpic() && !flow.phases().contains(c.id()))) {
                continue;
            }
            String reason = text(wf.state.get(c.when() + "Reason"));
            if (!truthy(wf.state.get(c.when()))) {
                Object value = wf.state.get(c.when());
                history(wf, persona, "skipped", c.id(), c.title() + " is not needed (" + c.when() + " is "
                        + (value == null ? "not set" : value) + ")"
                        + (reason == null ? "" : ": " + reason));
                continue;
            }
            PhaseState added = phaseState(c);
            added.summary = reason == null ? "Added because " + c.when() + " is true" : reason;
            wf.phases.add(insertAt++, added);
            history(wf, persona, "phase_added", c.id(), c.title() + " added for " + added.persona
                    + (reason == null ? "" : ": " + reason));
        }
    }

    private static boolean truthy(Object value) {
        return value instanceof Boolean b ? b : value != null && List.of("true", "yes", "y", "1").contains(value.toString().trim().toLowerCase());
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

    // ---- epics ----------------------------------------------------------------------------------

    /** The architect's breakdown: {"stories": [...]} or a bare array in <splitAfter>/stories.json. */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> readStories(Workflow epic) {
        Path file = store.docsDir(epic.key).resolve(packs.pack().epicFlow().splitAfter()).resolve("stories.json");
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            Object parsed = Json.MAPPER.readValue(file.toFile(), Object.class);
            Object list = parsed instanceof Map<?, ?> m ? m.get("stories") : parsed;
            if (!(list instanceof List<?> items)) {
                return List.of();
            }
            List<Map<String, Object>> result = new ArrayList<>();
            for (Object item : items) {
                if (item instanceof Map<?, ?> story) {
                    result.add((Map<String, Object>) story);
                }
            }
            return result;
        } catch (Exception e) {
            log.warn("Unreadable stories.json for {}: {}", epic.key, e.getMessage());
            return List.of();
        }
    }

    /** Null when the breakdown can be split, otherwise what is wrong with it. */
    private static String storyProblem(List<Map<String, Object>> stories) {
        if (stories == null) {
            return "the architect did not write stories.json.";
        }
        if (stories.isEmpty()) {
            return "stories.json has no stories (or is not valid JSON).";
        }
        for (int i = 0; i < stories.size(); i++) {
            if (text(stories.get(i).get("title")) == null) {
                return "story " + (i + 1) + " in stories.json has no title.";
            }
        }
        if (stories.size() > 20) {
            return "stories.json has " + stories.size() + " stories; split the epic into at most 20.";
        }
        return null;
    }

    /** Creates one story workflow per entry; only the first is open, the rest wait their turn. */
    private void splitEpic(Workflow epic, List<Map<String, Object>> breakdown, String persona) {
        EpicFlow flow = packs.pack().epicFlow();
        Path epicDocs = store.docsDir(epic.key);
        String baseBranch = text(epic.state.get("baseBranch"));
        if (baseBranch == null) {
            baseBranch = epic.repos.isEmpty() || epic.repos.get(0).defaultBranch == null ? "main" : epic.repos.get(0).defaultBranch;
        }
        String previousBranch = null;
        int count = breakdown.size();
        Map<String, Integer> load = openLoad();
        for (int i = 0; i < count; i++) {
            Map<String, Object> item = breakdown.get(i);
            String key = epic.key + "-S" + (i + 1);
            if (store.exists(key)) {
                throw ApiException.conflict("Story " + key + " already exists. Remove it (or reset the demo) before splitting " + epic.key + " again.");
            }
            Workflow story = new Workflow();
            story.key = key;
            story.type = Workflow.TYPE_STORY;
            story.parentKey = epic.key;
            story.parentTitle = epic.title;
            story.order = i + 1;
            story.storyCount = count;
            story.title = text(item.get("title"));
            story.source = "epic";
            story.jiraUrl = epic.jiraUrl;
            story.createdAt = now();
            story.updatedAt = story.createdAt;
            story.createdBy = persona;
            story.requirement = storyRequirement(epic, story, item);
            String branch = text(item.get("branch"));
            if (branch == null || !branch.matches("[A-Za-z0-9._/-]+")) {
                branch = "feature/" + key + "-" + slug(story.title);
            }
            String storyBase = previousBranch == null ? baseBranch : previousBranch;
            for (Workflow.Repo r : epic.repos) {
                Workflow.Repo copy = new Workflow.Repo();
                copy.name = r.name;
                copy.url = r.url;
                copy.defaultBranch = r.defaultBranch;
                copy.branch = branch;
                story.repos.add(copy);
            }
            boolean reached = false;
            for (Phase phase : packs.pack().phases()) {
                if (phase.conditional() && epic.phase(phase.id()) == null) {
                    continue; // e.g. no UX phase when the epic has no UI change
                }
                PhaseState ps = phaseState(phase);
                if (phase.id().equals(flow.storyStartsAt())) {
                    reached = true;
                }
                if (!reached) {
                    ps.status = PhaseState.APPROVED;
                    ps.completedAt = story.createdAt;
                    ps.approvedAt = story.createdAt;
                    ps.approvedBy = epic.phase(phase.id()) != null ? epic.phase(phase.id()).approvedBy : persona;
                    if (phase.id().equals("requirement")) {
                        ps.summary = "Story " + story.order + " of " + count + " from epic " + epic.key;
                        ps.artifacts.add("requirement.md");
                        ps.artifacts.add("epic.md");
                    } else if (epic.phase(phase.id()) != null) {
                        Path from = epicDocs.resolve(phase.id());
                        Path to = store.docsDir(key).resolve(phase.id());
                        if (Files.isDirectory(from)) {
                            FileUtil.copyTree(from, to);
                        }
                        ps.artifacts = FileUtil.listFiles(to).stream().map(f -> phase.id() + "/" + f).toList();
                        ps.summary = "From epic " + epic.key + ": " + (epic.phase(phase.id()).summary == null ? "" : epic.phase(phase.id()).summary);
                    } else {
                        ps.summary = "Not run for stories of an epic";
                    }
                } else if (phase.id().equals(flow.storyStartsAt())) {
                    ps.status = i == 0 ? PhaseState.READY : PhaseState.LOCKED;
                }
                story.phases.add(ps);
            }
            story.currentPhase = flow.storyStartsAt();
            story.status = i == 0 ? Workflow.IN_PROGRESS : Workflow.QUEUED;
            story.state.put("key", key);
            story.state.put("title", story.title);
            story.state.put("type", Workflow.TYPE_STORY);
            story.state.put("epic", epic.key);
            story.state.put("storyOrder", story.order);
            story.state.put("storyCount", count);
            story.state.put("branch", branch);
            story.state.put("baseBranch", storyBase);
            history(story, persona, "created", "requirement", "Story " + story.order + " of " + count + " split from epic " + epic.key);
            assign(story, load, "auto");
            history(story, persona, i == 0 ? "opened" : "queued", flow.storyStartsAt(), i == 0
                    ? "First story of the epic: ready for the developer"
                    : "Waits until " + epic.key + "-S" + i + " is ready to deploy");
            FileUtil.write(store.docsDir(key).resolve("requirement.md"), story.requirement);
            FileUtil.write(store.docsDir(key).resolve("epic.md"), epic.requirement == null ? "" : epic.requirement);
            writeStateFile(story);
            store.save(story);
            epic.stories.add(key);
            previousBranch = branch;
        }
        PhaseState stories = epic.phase(Workflow.STORIES_PHASE);
        if (stories != null) {
            stories.status = PhaseState.READY;
            stories.startedAt = now();
            stories.summary = "0 of " + count + " stories ready to deploy. Next: " + epic.key + "-S1";
            epic.currentPhase = stories.id;
        }
        history(epic, persona, "split", flow.splitAfter(), "Split into " + count + " stories: "
                + String.join(", ", epic.stories) + ". They run one at a time.");
        comment(epic, "[AIDLC] Epic split into " + count + " stories by the architect: "
                + String.join("; ", epic.stories.stream().map(k -> k + " " + store.load(k).title).toList())
                + ". They run one at a time, starting with " + epic.key + "-S1.");
    }

    /** A story is ready to deploy: open the next one, or finish the epic. */
    private void storyCompleted(Workflow story, String persona) {
        Workflow epic = store.load(story.parentKey);
        if (epic == null) {
            return;
        }
        String startsAt = packs.pack().epicFlow().storyStartsAt();
        int done = 0;
        Workflow next = null;
        for (String key : epic.stories) {
            Workflow s = key.equals(story.key) ? story : store.load(key);
            if (s == null) {
                continue;
            }
            if (Workflow.COMPLETED.equals(s.status)) {
                done++;
            } else if (next == null) {
                next = s;
            }
        }
        if (next != null && Workflow.QUEUED.equals(next.status)) {
            next.status = Workflow.IN_PROGRESS;
            PhaseState first = next.phase(startsAt);
            if (first != null && PhaseState.LOCKED.equals(first.status)) {
                first.status = PhaseState.READY;
            }
            next.currentPhase = startsAt;
            history(next, persona, "opened", startsAt, story.key + " is ready to deploy, so this story is open for the developer");
            writeStateFile(next);
            touch(next);
        }
        PhaseState stories = epic.phase(Workflow.STORIES_PHASE);
        int total = epic.stories.size();
        if (done >= total) {
            if (stories != null) {
                stories.status = PhaseState.APPROVED;
                stories.completedAt = now();
                stories.approvedBy = persona;
                stories.approvedAt = stories.completedAt;
                stories.summary = "All " + total + " stories are ready to deploy";
            }
            epic.status = Workflow.COMPLETED;
            history(epic, persona, "completed", Workflow.STORIES_PHASE, "All " + total + " stories are ready to deploy");
            comment(epic, "[AIDLC] All " + total + " stories of the epic are ready to deploy.");
        } else {
            if (stories != null) {
                stories.summary = done + " of " + total + " stories ready to deploy. Next: " + (next == null ? "?" : next.key);
            }
            history(epic, persona, "story_done", Workflow.STORIES_PHASE, story.key + " is ready to deploy ("
                    + done + " of " + total + "). Next: " + (next == null ? "?" : next.key));
        }
        writeStateFile(epic);
        touch(epic);
    }

    private static String storyRequirement(Workflow epic, Workflow story, Map<String, Object> item) {
        StringBuilder md = new StringBuilder("# ").append(story.key).append(": ").append(story.title).append("\n\n");
        md.append("Story ").append(story.order).append(" of ").append(story.storyCount).append(" of epic **")
                .append(epic.key).append(": ").append(epic.title).append("**. The whole epic is in `epic.md`; ")
                .append("its analysis and design are in `sme/` and `architecture/`")
                .append(epic.phase("ux") != null ? ", and the UX design and HTML mock are in `ux/`" : "")
                .append(". Deliver only this story.\n\n");
        String description = text(item.get("description"));
        if (description != null) {
            md.append(description).append("\n\n");
        }
        Object criteria = item.get("acceptanceCriteria");
        if (criteria instanceof List<?> list && !list.isEmpty()) {
            md.append("## Acceptance criteria\n\n");
            list.forEach(c -> md.append("- ").append(c).append("\n"));
            md.append("\n");
        } else if (text(criteria) != null) {
            md.append("## Acceptance criteria\n\n").append(text(criteria)).append("\n\n");
        }
        Object repos = item.get("repos");
        if (repos instanceof List<?> list && !list.isEmpty()) {
            md.append("Repositories: ").append(String.join(", ", list.stream().map(String::valueOf).toList())).append("\n");
        }
        return md.toString();
    }

    private static String slug(String title) {
        String s = title.toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceAll("(^-+|-+$)", "");
        if (s.length() > 40) {
            s = s.substring(0, 40).replaceAll("-+$", "");
        }
        return s.isEmpty() ? "story" : s;
    }

    /** For an epic, a fresh view of its stories (status, phase, branch). */
    private void fillStoryRefs(Workflow wf) {
        wf.storyRefs = new ArrayList<>();
        if (!wf.isEpic()) {
            return;
        }
        for (String key : wf.stories) {
            Workflow s = store.load(key);
            if (s == null) {
                continue;
            }
            Workflow.StoryRef ref = new Workflow.StoryRef();
            ref.key = s.key;
            ref.title = s.title;
            ref.order = s.order;
            ref.status = s.status;
            ref.currentPhase = s.currentPhase;
            PhaseState current = s.phase(s.currentPhase);
            ref.currentPhaseTitle = current == null ? null : current.title;
            ref.phaseStatus = current == null ? null : current.status;
            ref.branch = text(s.state.get("branch"));
            ref.summary = current == null ? null : current.summary;
            ref.assignee = s.assignee;
            wf.storyRefs.add(ref);
        }
    }

    /** Jira comments go to the story's own issue, or to its epic for stories split by the factory. */
    private void comment(Workflow wf, String body) {
        if (wf.parentKey != null) {
            jira.commentAsync(wf.parentKey, body.replaceFirst("^\\[AIDLC\\]", "[AIDLC " + wf.key + "]"));
        } else {
            jira.commentAsync(wf.key, body);
        }
    }

    private static PhaseState phaseState(Phase phase) {
        PhaseState ps = new PhaseState();
        ps.id = phase.id();
        ps.title = phase.title();
        ps.group = phase.group();
        ps.persona = phase.persona();
        ps.approver = phase.approver();
        ps.agents = new ArrayList<>(phase.agents() == null ? List.of() : phase.agents());
        ps.placeholder = phase.placeholder();
        ps.manualApproval = phase.manualApproval();
        if (phase.placeholder()) {
            ps.summary = phase.description();
        }
        return ps;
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

    /** Team Lead was merged into Architect: workflows saved before that still name it. */
    static String canonical(String persona) {
        return "team-lead".equals(persona) ? "architect" : persona;
    }

    private static void checkApprover(PhaseState ps, String persona) {
        if (persona == null || !canonical(persona).equals(canonical(ps.approver))) {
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
