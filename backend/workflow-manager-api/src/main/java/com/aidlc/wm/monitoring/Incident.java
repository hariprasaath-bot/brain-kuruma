package com.aidlc.wm.monitoring;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.ArrayList;
import java.util.List;

/** An incident opened by the monitoring agent, with its triage. Stored in data/monitoring/incidents.json. */
public class Incident {

    public static final String TRIAGING = "triaging";
    public static final String AWAITING_DECISION = "awaiting_decision";
    public static final String STORY_CREATED = "story_created";
    public static final String DISMISSED = "dismissed";

    public String id;
    public String app;
    public String ruleId;
    public String title;
    public String severity;
    /** triaging, awaiting_decision, story_created, dismissed */
    public String status;
    public String openedAt;
    public String updatedAt;
    public String closedAt;

    public String metric;
    public String unit;
    public double threshold;
    /** Value when the incident opened, and the worst value seen since. */
    public double value;
    public double peak;
    /** Is the rule still breached? It goes false once the metric is back to normal for a while. */
    public boolean firing = true;
    public String recoveredAt;
    /** Checks in a row with the rule quiet; six of them mean recovered. */
    @JsonIgnore
    public int quietPoints;

    public Triage triage = new Triage();

    public String storyKey;
    public String storyUrl;
    public String jiraUrl;
    public String decidedBy;
    public String dismissReason;

    @JsonIgnore
    public boolean open() {
        return TRIAGING.equals(status) || AWAITING_DECISION.equals(status);
    }

    public static class Triage {
        public String agent = "monitor";
        public String startedAt;
        public String finishedAt;
        public List<Step> steps = new ArrayList<>();
        public List<String> logs = new ArrayList<>();
        public String summary;
        public String rootCause;
        public String confidence;
        public String impact;
        public String mitigation;
        public List<String> fix = new ArrayList<>();
        public List<String> acceptance = new ArrayList<>();
        public List<String> plan = new ArrayList<>();
        public String storyTitle;
        public String storyRequirement;
    }

    public static class Step {
        public String at;
        public String kind;
        public String text;

        public Step() {
        }

        Step(String at, String kind, String text) {
            this.at = at;
            this.kind = kind;
            this.text = text;
        }
    }
}
