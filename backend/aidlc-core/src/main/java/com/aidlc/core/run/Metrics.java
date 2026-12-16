package com.aidlc.core.run;

/** Run metrics the Factory CLI collects from the harness stream (agentic observability). */
public final class Metrics {

    private int turns;
    private int toolCalls;
    private long inputTokens;
    private long outputTokens;
    private double cost;
    private int failures;

    public synchronized void turn() {
        turns++;
    }

    public synchronized void toolCall() {
        toolCalls++;
    }

    public synchronized void failure() {
        failures++;
    }

    public synchronized void tokens(long input, long output) {
        inputTokens += Math.max(0, input);
        outputTokens += Math.max(0, output);
    }

    public synchronized void cost(double value) {
        cost += Math.max(0, value);
    }

    /** Some harnesses report totals at the end; keep the larger of the two counts. */
    public synchronized void atLeast(int totalTurns, long totalInput, long totalOutput, double totalCost) {
        turns = Math.max(turns, totalTurns);
        inputTokens = Math.max(inputTokens, totalInput);
        outputTokens = Math.max(outputTokens, totalOutput);
        cost = Math.max(cost, totalCost);
    }

    public synchronized Snapshot snapshot() {
        return new Snapshot(turns, toolCalls, inputTokens, outputTokens, Math.round(cost * 10000) / 10000.0, failures);
    }

    public record Snapshot(int turns, int toolCalls, long inputTokens, long outputTokens, double cost, int failures) {
        public static Snapshot empty() {
            return new Snapshot(0, 0, 0, 0, 0, 0);
        }
    }
}
