package com.aidlc.core.run;

/**
 * One normalised event of an agent run. The Factory CLI prints one per line (JSONL) on stdout,
 * whatever the harness; the Workflow Manager stores and streams them to the UI unchanged.
 *
 * <p>Types: run.started, step, text, tool, usage, artifact, log, raw, run.finished.
 */
public record RunEvent(
        long seq,
        String ts,
        String type,
        String message,
        String level,
        String text,
        String tool,
        String detail,
        String status,
        String path,
        Metrics.Snapshot metrics) {

    public static Builder of(String type) {
        return new Builder(type);
    }

    public RunEvent withSeq(long newSeq, String newTs) {
        return new RunEvent(newSeq, newTs, type, message, level, text, tool, detail, status, path, metrics);
    }

    public static final class Builder {
        private final String type;
        private String message;
        private String level;
        private String text;
        private String tool;
        private String detail;
        private String status;
        private String path;
        private Metrics.Snapshot metrics;

        private Builder(String type) {
            this.type = type;
        }

        public Builder message(String value) {
            this.message = value;
            return this;
        }

        public Builder level(String value) {
            this.level = value;
            return this;
        }

        public Builder text(String value) {
            this.text = value;
            return this;
        }

        public Builder tool(String value) {
            this.tool = value;
            return this;
        }

        public Builder detail(String value) {
            this.detail = value;
            return this;
        }

        public Builder status(String value) {
            this.status = value;
            return this;
        }

        public Builder path(String value) {
            this.path = value;
            return this;
        }

        public Builder metrics(Metrics.Snapshot value) {
            this.metrics = value;
            return this;
        }

        public RunEvent build() {
            return new RunEvent(0, null, type, message, level, text, tool, detail, status, path, metrics);
        }
    }
}
