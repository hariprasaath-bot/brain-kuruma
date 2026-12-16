package com.aidlc.cli;

import com.aidlc.core.Json;
import com.aidlc.core.run.Metrics;
import com.aidlc.core.run.RunEvent;

import java.io.FileOutputStream;
import java.io.FileDescriptor;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Writes normalised run events as JSON lines to stdout. stdout carries nothing else:
 * the Workflow Manager reads it line by line and streams it to the UI.
 */
public class EventSink {

    private final PrintStream out;
    private final AtomicLong seq = new AtomicLong();
    private final Metrics metrics = new Metrics();

    public EventSink() {
        this(new PrintStream(new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8));
    }

    public EventSink(PrintStream out) {
        this.out = out;
    }

    public Metrics metrics() {
        return metrics;
    }

    public synchronized void emit(RunEvent event) {
        out.println(Json.line(event.withSeq(seq.incrementAndGet(), Instant.now().toString())));
        out.flush();
    }

    public void step(String message) {
        emit(RunEvent.of("step").message(message).build());
    }

    public void info(String message) {
        emit(RunEvent.of("log").level("info").message(message).build());
    }

    public void warn(String message) {
        emit(RunEvent.of("log").level("warn").message(message).build());
    }

    public void error(String message) {
        metrics.failure();
        emit(RunEvent.of("log").level("error").message(message).build());
    }

    public void text(String text) {
        if (text != null && !text.isBlank()) {
            emit(RunEvent.of("text").text(text).build());
        }
    }

    /** The model's reasoning, shown dimmed and collapsed in the run console. */
    public void thinking(String text) {
        if (text != null && !text.isBlank()) {
            emit(RunEvent.of("thinking").text(text).build());
        }
    }

    /** Callers count the call in {@link Metrics#toolCall()} once, whatever events the harness sends. */
    public void tool(String tool, String detail, String status) {
        emit(RunEvent.of("tool").tool(tool).detail(truncate(detail, 400)).status(status).build());
    }

    public void usage() {
        emit(RunEvent.of("usage").metrics(metrics.snapshot()).build());
    }

    public void artifact(String path) {
        emit(RunEvent.of("artifact").path(path).build());
    }

    public void raw(String line) {
        emit(RunEvent.of("raw").message(truncate(line, 2000)).build());
    }

    public static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        String oneLine = value.replace("\r", "");
        return oneLine.length() <= max ? oneLine : oneLine.substring(0, max) + " …";
    }
}
