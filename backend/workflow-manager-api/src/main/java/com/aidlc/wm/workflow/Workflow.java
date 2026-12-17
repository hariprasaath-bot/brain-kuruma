package com.aidlc.wm.workflow;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One Jira story or epic moving through the AIDLC lifecycle. Stored as data/workflows/{key}/workflow.json.
 * An epic runs the discovery and design phases, then its architect splits it into stories; each story
 * is its own workflow (parentKey = the epic) and they run one at a time.
 */
public class Workflow {

    public static final String IN_PROGRESS = "in_progress";
    public static final String COMPLETED = "completed";
    /** A story waiting for the story before it to be ready to deploy. */
    public static final String QUEUED = "queued";

    public static final String TYPE_STORY = "story";
    public static final String TYPE_EPIC = "epic";
    /** The synthetic last phase of an epic, which tracks its stories. */
    public static final String STORIES_PHASE = "stories";

    public String key;
    public String type = TYPE_STORY;
    /** For a story split from an epic: the epic's key, title, this story's position and the story count. */
    public String parentKey;
    public String parentTitle;
    public Integer order;
    public Integer storyCount;
    /** For an epic: its stories' keys, in the order they run. */
    public List<String> stories = new ArrayList<>();
    /** For an epic: a live view of its stories, filled when the epic is read (not authoritative). */
    public List<StoryRef> storyRefs = new ArrayList<>();
    public String title;
    public String jiraUrl;
    public String requirement;
    public String source;
    public String status = IN_PROGRESS;
    public String currentPhase;
    public String createdAt;
    public String updatedAt;
    public String createdBy;
    /** The developer who delivers this story, picked from the Team when the design is approved. */
    public Assignee assignee;
    public List<Repo> repos = new ArrayList<>();
    public List<PhaseState> phases = new ArrayList<>();
    public List<HistoryEntry> history = new ArrayList<>();
    /** Shared state the agents hand to each other (branch, baseBranch, uatUrl, coverage …). */
    public Map<String, Object> state = new LinkedHashMap<>();

    public PhaseState phase(String id) {
        return phases.stream().filter(p -> p.id.equals(id)).findFirst().orElse(null);
    }

    @com.fasterxml.jackson.annotation.JsonIgnore
    public boolean isEpic() {
        return TYPE_EPIC.equals(type);
    }

    public static class StoryRef {
        public String key;
        public String title;
        public Integer order;
        public String status;
        public String currentPhase;
        public String currentPhaseTitle;
        public String phaseStatus;
        public String branch;
        public String summary;
        public Assignee assignee;
    }

    public static class Assignee {
        public String name;
        public String email;
        public String assignedAt;
        /** "auto" when the factory picked them, else the persona that reassigned. */
        public String assignedBy;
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
        /** Shown in the lifecycle but cannot run yet (e.g. production deploy). */
        public boolean placeholder;
        /** The approver may approve without running the agent (lifecycle.yaml manualApproval). */
        public boolean manualApproval;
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
