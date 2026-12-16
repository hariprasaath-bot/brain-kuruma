package com.aidlc.cli;

import com.aidlc.core.CommandResolver;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Runs external commands (git, mvn, harness CLIs) and hands their output over line by line. */
public final class ProcessRunner {

    private ProcessRunner() {
    }

    public record Result(int exitCode, List<String> output) {
        public boolean ok() {
            return exitCode == 0;
        }

        public String tail(int lines) {
            int from = Math.max(0, output.size() - lines);
            return String.join("\n", output.subList(from, output.size()));
        }
    }

    /** Start a process; stdout and stderr are merged unless a separate stderr consumer is given. */
    public static Process start(List<String> command, Path dir, Map<String, String> env, boolean mergeErr) throws IOException {
        List<String> argv = new ArrayList<>(CommandResolver.argv(command.get(0)));
        argv.addAll(command.subList(1, command.size()));
        ProcessBuilder builder = new ProcessBuilder(argv).directory(dir.toFile()).redirectErrorStream(mergeErr);
        builder.environment().putAll(env);
        // Java changes the child's working directory but not PWD; tools that trust PWD (OpenCode
        // opens its session there) would otherwise work in the Factory CLI's own folder.
        builder.environment().put("PWD", dir.toAbsolutePath().toString());
        builder.redirectInput(ProcessBuilder.Redirect.from(nullDevice()));
        return builder.start();
    }

    /** Run to completion, collecting output (capped), with a timeout. */
    public static Result run(List<String> command, Path dir, Map<String, String> env, long timeoutSeconds,
                             Consumer<String> onLine) {
        List<String> output = new ArrayList<>();
        try {
            Process process = start(command, dir, env, true);
            Thread reader = Thread.ofVirtual().start(() -> pump(process, line -> {
                synchronized (output) {
                    if (output.size() < 5000) {
                        output.add(line);
                    }
                }
                if (onLine != null) {
                    onLine.accept(line);
                }
            }));
            boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly();
                output.add("Timed out after " + timeoutSeconds + "s");
                return new Result(124, output);
            }
            reader.join(5000);
            return new Result(process.exitValue(), output);
        } catch (IOException e) {
            output.add(e.getMessage());
            return new Result(127, output);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Result(130, output);
        }
    }

    public static void pump(Process process, Consumer<String> onLine) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                onLine.accept(line);
            }
        } catch (IOException ignored) {
            // process ended
        }
    }

    private static java.io.File nullDevice() {
        return new java.io.File(CommandResolver.isWindows() ? "NUL" : "/dev/null");
    }
}
