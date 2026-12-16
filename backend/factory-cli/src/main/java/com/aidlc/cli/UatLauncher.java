package com.aidlc.cli;

import com.aidlc.core.FileUtil;
import com.aidlc.core.Json;
import com.fasterxml.jackson.databind.JsonNode;

import java.io.File;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Trusted Factory CLI step for the UAT phase. The deploy agent only builds the jar and writes
 * deploy-request.json; the CLI owns long-running processes because the agent's workspace is deleted.
 * It copies the jar out of the workspace, stops the previous UAT of the same story, starts the jar
 * on a free port and waits for its health endpoint.
 */
public final class UatLauncher {

    private static final Duration HEALTH_TIMEOUT = Duration.ofSeconds(90);

    private UatLauncher() {
    }

    /** Returns the state update to merge (uatUrl, uatPid, uatPort), or null when there is nothing to launch. */
    public static Map<String, Object> launch(RunContext ctx) throws Exception {
        Path request = ctx.phaseDir().resolve("deploy-request.json");
        if (!Files.exists(request)) {
            ctx.sink().warn("No deploy-request.json from the deploy agent; nothing to start.");
            return null;
        }
        JsonNode req = Json.MAPPER.readTree(request.toFile());
        Path jar = ctx.workspace().resolve(req.path("jar").asText()).normalize();
        if (!jar.startsWith(ctx.workspace()) || !Files.isRegularFile(jar)) {
            ctx.sink().error("deploy-request.json points at a jar that does not exist in the workspace: " + req.path("jar").asText());
            return null;
        }
        String healthPath = req.path("healthPath").asText("/actuator/health");

        Path dir = Path.of(ctx.spec().deploymentsDir()).resolve(ctx.key()).toAbsolutePath();
        Files.createDirectories(dir);
        stopPrevious(ctx, dir);
        Path deployedJar = dir.resolve(jar.getFileName());
        Files.copy(jar, deployedJar, StandardCopyOption.REPLACE_EXISTING);

        int port = freePort();
        Path log = dir.resolve("uat.log");
        ctx.sink().step("Starting " + jar.getFileName() + " on port " + port);
        ctx.sink().metrics().toolCall();
        ctx.sink().tool("factory.uat", "java -jar " + jar.getFileName() + " --server.port=" + port, "started");
        String java = ProcessHandle.current().info().command().orElse("java");
        ProcessBuilder builder = new ProcessBuilder(java, "-jar", deployedJar.toString(), "--server.port=" + port)
                .directory(dir.toFile())
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.to(log.toFile()))
                .redirectInput(ProcessBuilder.Redirect.from(new File(System.getProperty("os.name").toLowerCase().contains("win") ? "NUL" : "/dev/null")));
        Process process = builder.start();
        long pid = process.pid();
        Files.writeString(dir.resolve("uat.pid"), Long.toString(pid));

        String url = "http://localhost:" + port;
        boolean healthy = waitForHealth(ctx, process, url + healthPath);
        if (!healthy) {
            List<String> tail = Files.exists(log) ? Files.readAllLines(log) : List.of();
            ctx.sink().error("UAT did not become healthy. Last log lines:\n"
                    + String.join("\n", tail.subList(Math.max(0, tail.size() - 15), tail.size())));
            process.destroyForcibly();
            ctx.sink().tool("factory.uat", url + healthPath, "failed");
            return null;
        }
        ctx.sink().tool("factory.uat", url + healthPath + " → UP", "completed");
        ctx.sink().step("UAT is running at " + url + " (pid " + pid + ")");
        Path md = ctx.phaseDir().resolve("deployment.md");
        String existing = Files.exists(md) ? FileUtil.read(md) : "# UAT deployment: " + ctx.key() + "\n";
        FileUtil.write(md, existing.stripTrailing() + "\n\n## Running\n\n- UAT URL: " + url + "\n- Health: " + url + healthPath
                + " → UP\n- Port: " + port + "\n- PID: " + pid + "\n- Log: deployments/" + ctx.key() + "/uat.log\n");
        return Map.of("uatUrl", url, "uatPort", port, "uatPid", pid);
    }

    private static void stopPrevious(RunContext ctx, Path dir) {
        Path pidFile = dir.resolve("uat.pid");
        if (!Files.exists(pidFile)) {
            return;
        }
        try {
            long pid = Long.parseLong(Files.readString(pidFile).trim());
            ProcessHandle.of(pid).ifPresent(handle -> {
                ctx.sink().info("Stopping the previous UAT of " + ctx.key() + " (pid " + pid + ")");
                handle.destroy();
                try {
                    handle.onExit().get(10, java.util.concurrent.TimeUnit.SECONDS);
                } catch (Exception e) {
                    handle.destroyForcibly();
                }
            });
        } catch (Exception e) {
            ctx.sink().warn("Could not stop the previous UAT: " + e.getMessage());
        }
    }

    private static boolean waitForHealth(RunContext ctx, Process process, String healthUrl) throws InterruptedException {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        long deadline = System.currentTimeMillis() + HEALTH_TIMEOUT.toMillis();
        int attempt = 0;
        while (System.currentTimeMillis() < deadline) {
            if (!process.isAlive()) {
                return false;
            }
            try {
                HttpResponse<String> response = http.send(HttpRequest.newBuilder(URI.create(healthUrl))
                        .timeout(Duration.ofSeconds(3)).build(), HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() == 200) {
                    return true;
                }
            } catch (Exception ignored) {
                // not up yet
            }
            if (++attempt % 5 == 0) {
                ctx.sink().info("Waiting for " + healthUrl + " …");
            }
            Thread.sleep(1000);
        }
        return false;
    }

    private static int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            socket.setReuseAddress(true);
            return socket.getLocalPort();
        }
    }
}
