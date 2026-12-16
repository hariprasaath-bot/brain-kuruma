package com.aidlc.core.run;

import java.util.List;
import java.util.Map;

/** Written by the Factory CLI to {@code <outDir>/result.json} when a run ends. */
public record RunResult(
        String status,
        int exitCode,
        long durationMs,
        Metrics.Snapshot metrics,
        List<String> artifacts,
        Map<String, Object> stateUpdate,
        String error) {

    public static final String SUCCEEDED = "succeeded";
    public static final String FAILED = "failed";
    public static final String CANCELLED = "cancelled";
}
