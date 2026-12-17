package com.aidlc.cli.harness;

import com.aidlc.cli.EventSink;
import com.aidlc.cli.RunContext;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** A harness that prints its final result but never exits must not hang the run. */
class CliHarnessAdapterTest {

    private static final boolean WINDOWS = System.getProperty("os.name").toLowerCase().contains("win");

    /** Fake harness: prints the given JSON line, then sleeps for {@code sleepSeconds}. */
    private static final class FakeHarness extends CliHarnessAdapter {
        private final String json;
        private final int sleepSeconds;

        FakeHarness(String json, int sleepSeconds) {
            this.json = json;
            this.sleepSeconds = sleepSeconds;
        }

        @Override
        public String id() {
            return "fake";
        }

        @Override
        public List<String> compile(RunContext ctx) {
            return List.of();
        }

        @Override
        protected List<String> command(RunContext ctx) {
            // The JSON goes through a file: Windows argument quoting would strip its double quotes.
            Path file = ctx.workspace().resolve("line.json");
            try {
                java.nio.file.Files.writeString(file, json + "\n");
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            if (WINDOWS) {
                return List.of("powershell", "-NoProfile", "-Command",
                        "Get-Content line.json; [Console]::Out.Flush(); Start-Sleep -Seconds " + sleepSeconds);
            }
            return List.of("sh", "-c", "cat line.json; sleep " + sleepSeconds);
        }

        @Override
        protected void onJson(RunContext ctx, JsonNode node) {
            if ("result".equals(text(node, "type"))) {
                resultReceived(ctx, node.path("is_error").asBoolean(false));
            }
        }

        @Override
        protected long exitGraceMillis() {
            return 1500;
        }
    }

    private static RunContext context(Path dir) {
        PrintStream out = new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8);
        return new RunContext(null, null, null, null, dir, new EventSink(out));
    }

    @Test
    void stopsAHarnessThatHangsAfterItsResult(@TempDir Path dir) throws Exception {
        long start = System.nanoTime();
        int exit = new FakeHarness("{\"type\":\"result\",\"is_error\":false}", 120).execute(context(dir));
        long seconds = (System.nanoTime() - start) / 1_000_000_000L;

        assertThat(exit).isZero();
        assertThat(seconds).isLessThan(30);
    }

    @Test
    void anErrorResultStillFailsTheRun(@TempDir Path dir) throws Exception {
        int exit = new FakeHarness("{\"type\":\"result\",\"is_error\":true}", 120).execute(context(dir));

        assertThat(exit).isEqualTo(1);
    }

    @Test
    void aHarnessThatExitsOnItsOwnKeepsItsExitCode(@TempDir Path dir) throws Exception {
        int exit = new FakeHarness("{\"type\":\"assistant\"}", 0).execute(context(dir));

        assertThat(exit).isZero();
    }
}
