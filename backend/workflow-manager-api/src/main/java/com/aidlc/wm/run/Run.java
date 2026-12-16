package com.aidlc.wm.run;

import com.aidlc.core.run.Metrics;

/** One agent run. Stored as data/runs/{id}/run.json; events in events.jsonl next to it. */
public class Run {

    public static final String RUNNING = "running";
    public static final String SUCCEEDED = "succeeded";
    public static final String FAILED = "failed";
    public static final String CANCELLED = "cancelled";

    public String id;
    public String workflowKey;
    public String phase;
    public String agent;
    public String harness;
    public String persona;
    public String prompt;
    public String model;
    public String status = RUNNING;
    public String startedAt;
    public String finishedAt;
    public long durationMs;
    public Integer exitCode;
    public String error;
    public Metrics.Snapshot metrics = Metrics.Snapshot.empty();
}
