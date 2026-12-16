package com.aidlc.wm.workflow;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One Jira story moving through the AIDLC lifecycle. Stored as data/workflows/{key}/workflow.json. */
public class Workflow {

    public static final String IN_PROGRESS = "in_progress";
    public static final String COMPLETED = "completed";

    public String key;
    public String title;
    public String jiraUrl;
    public String requirement;
    public String source;
    public String status = IN_PROGRESS;
    public String currentPhase;
    public String createdAt;
    public String updatedAt;
    public String createdBy;
    public List<Repo> repos = new ArrayList<>();
    public List<PhaseState> phases = new ArrayList<>();
    public List<HistoryEntry> history = new ArrayList<>();
    /** Shared state the agents hand to each other (branch, baseBranch, uatUrl, coverage …). */
    public Map<String, Object> state = new LinkedHashMap<>();

    public PhaseState phase(String id) {
        return phases.stream().filter(p -> p.id.equals(id)).findFirst().orElse(null);
    }

    public static class Repo {
        public String name;
        public String url;
        public String defaultBranch;
        public String branch;
    }

    public static class PhaseState {
        public static final String LOCKED = "locked";
        public static final String READY = "ready";
        public static final String RUNNING = "running";
        public static final String AWAITING_APPROVAL = "awaiting_approval";
        public static final String APPROVED = "approved";
        public static final String CHANGES_REQUESTED = "changes_requested";
        public static final String FAILED = "failed";

        public String id;
        public String title;
        public String group;
        public String persona;
        public String approver;
        public List<String> agents = new ArrayList<>();
        public String status = LOCKED;
        public String startedAt;
        public String completedAt;
        public String approvedBy;
        public String approvedAt;
        public String summary;
        public List<String> runs = new ArrayList<>();
        public List<String> artifacts = new ArrayList<>();
        public List<Feedback> feedback = new ArrayList<>();
    }

    public static class Feedback {
        public String by;
        public String type;
        public String comment;
        public String at;
    }

    public static class HistoryEntry {
        public String at;
        public String persona;
        public String action;
        public String phase;
        public String detail;
    }
}
