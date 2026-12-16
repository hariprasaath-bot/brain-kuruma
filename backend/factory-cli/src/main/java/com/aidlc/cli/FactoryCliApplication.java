package com.aidlc.cli;

import com.aidlc.core.Json;
import com.aidlc.core.pack.Pack;
import com.aidlc.core.run.RunSpec;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * Factory CLI.
 * <pre>
 *   factory-cli run --spec run-spec.json        run one agent; JSONL events on stdout
 *   factory-cli compile --spec run-spec.json    write the harness files into a workspace and stop
 *   factory-cli version
 * </pre>
 */
@SpringBootApplication
public class FactoryCliApplication implements CommandLineRunner, ExitCodeGenerator {

    public static final String VERSION = "0.1.0";

    private int exitCode;

    public static void main(String[] args) {
        System.exit(SpringApplication.exit(SpringApplication.run(FactoryCliApplication.class, args)));
    }

    @Override
    public void run(String... args) throws Exception {
        List<String> argv = new ArrayList<>(Arrays.asList(args));
        String command = argv.isEmpty() ? "help" : argv.remove(0);
        switch (command) {
            case "run" -> exitCode = new FactoryRun(new EventSink()).run(readSpec(argv));
            case "compile" -> exitCode = compile(readSpec(argv));
            case "version" -> System.out.println("factory-cli " + VERSION);
            default -> {
                System.err.println("""
                        Usage:
                          factory-cli run --spec <run-spec.json>
                          factory-cli compile --spec <run-spec.json>
                          factory-cli version""");
                exitCode = "help".equals(command) ? 0 : 64;
            }
        }
    }

    private static RunSpec readSpec(List<String> argv) throws Exception {
        int i = argv.indexOf("--spec");
        if (i < 0 || i + 1 >= argv.size()) {
            throw new IllegalArgumentException("--spec <file> is required");
        }
        return Json.MAPPER.readValue(Path.of(argv.get(i + 1)).toFile(), RunSpec.class);
    }

    /** Compile only: shows exactly what a harness would receive, without running it. */
    private static int compile(RunSpec spec) throws Exception {
        EventSink sink = new EventSink();
        Pack pack = Pack.load(Path.of(spec.packDir()));
        var agent = pack.agent(spec.agent()).orElseThrow();
        var phase = pack.phase(spec.phase()).orElseThrow();
        Path ws = Path.of(spec.workspaceRoot()).toAbsolutePath().resolve("compile-" + UUID.randomUUID().toString().substring(0, 8));
        RunContext ctx = new RunContext(spec, pack, agent, phase, ws, sink);
        TaskComposer.write(ctx);
        List<String> files = FactoryRun.adapter(spec.harness()).compile(ctx);
        sink.step("Compiled into " + ws + ": " + String.join(", ", files));
        return 0;
    }

    @Override
    public int getExitCode() {
        return exitCode;
    }
}
