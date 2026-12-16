package com.aidlc.core;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Finds executables on PATH the way a shell would, including Windows .exe/.cmd/.bat shims
 * (npm installs opencode as opencode.cmd). .cmd and .bat files must run through cmd.exe.
 */
public final class CommandResolver {

    private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");

    private CommandResolver() {
    }

    public static boolean isWindows() {
        return WINDOWS;
    }

    /** Absolute path of the executable, if it can be found. */
    public static Optional<Path> find(String command) {
        if (command == null || command.isBlank()) {
            return Optional.empty();
        }
        Path direct = Path.of(command);
        if (command.contains("/") || command.contains("\\")) {
            return candidates(direct).stream().filter(Files::isRegularFile).findFirst();
        }
        String pathVar = System.getenv("PATH");
        if (pathVar == null) {
            return Optional.empty();
        }
        for (String dir : pathVar.split(File.pathSeparator)) {
            if (dir.isBlank()) {
                continue;
            }
            for (Path candidate : candidates(Path.of(dir.trim()).resolve(command))) {
                if (Files.isRegularFile(candidate)) {
                    return Optional.of(candidate);
                }
            }
        }
        return Optional.empty();
    }

    private static List<Path> candidates(Path base) {
        List<Path> result = new ArrayList<>();
        if (WINDOWS) {
            String name = base.getFileName().toString().toLowerCase(Locale.ROOT);
            if (name.endsWith(".exe") || name.endsWith(".cmd") || name.endsWith(".bat")) {
                result.add(base);
            } else {
                for (String ext : List.of(".exe", ".cmd", ".bat")) {
                    result.add(base.resolveSibling(base.getFileName() + ext));
                }
            }
        } else {
            result.add(base);
        }
        return result;
    }

    /** The argv prefix that runs the command (adds "cmd.exe /c" for Windows scripts). */
    public static List<String> argv(String command) {
        Path resolved = find(command).orElse(null);
        List<String> argv = new ArrayList<>();
        if (resolved == null) {
            argv.add(command);
            return argv;
        }
        String lower = resolved.toString().toLowerCase(Locale.ROOT);
        if (WINDOWS && (lower.endsWith(".cmd") || lower.endsWith(".bat"))) {
            argv.add("cmd.exe");
            argv.add("/c");
        }
        argv.add(resolved.toString());
        return argv;
    }
}
