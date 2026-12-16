package com.aidlc.wm.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Where everything lives. The AIDLC home is the folder that holds aidlc-pack/pack.yaml; it is found
 * by walking up from the working directory unless aidlc.home is set.
 */
@Component
public class AppPaths {

    private static final Logger log = LoggerFactory.getLogger(AppPaths.class);

    private final Path home;
    private final Path factoryCliJar;

    public AppPaths(@Value("${aidlc.home:}") String homeProperty,
                    @Value("${aidlc.factory-cli-jar:}") String jarProperty) {
        this.home = homeProperty.isBlank() ? detectHome() : Path.of(homeProperty).toAbsolutePath().normalize();
        this.factoryCliJar = jarProperty.isBlank()
                ? home.resolve("backend/factory-cli/target/factory-cli.jar")
                : Path.of(jarProperty).toAbsolutePath();
        log.info("AIDLC home: {}", home);
        log.info("Factory CLI: {}", factoryCliJar);
    }

    private static Path detectHome() {
        Path dir = Path.of("").toAbsolutePath();
        while (dir != null) {
            if (Files.exists(dir.resolve("aidlc-pack/pack.yaml"))) {
                return dir;
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException("Cannot find aidlc-pack/pack.yaml above " + Path.of("").toAbsolutePath()
                + ". Set aidlc.home.");
    }

    public Path home() {
        return home;
    }

    public Path packDir() {
        return home.resolve("aidlc-pack");
    }

    public Path dataDir() {
        return home.resolve("data");
    }

    public Path workflowsDir() {
        return dataDir().resolve("workflows");
    }

    public Path runsDir() {
        return dataDir().resolve("runs");
    }

    public Path deploymentsDir() {
        return home.resolve("deployments");
    }

    public Path defaultWorkspaceRoot() {
        return home.resolve("work");
    }

    public Path factoryCliJar() {
        return factoryCliJar;
    }
}
