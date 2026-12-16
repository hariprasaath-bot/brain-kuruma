package com.aidlc.cli;

import com.aidlc.core.run.RunSpec;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/** git commands for the workspace. Auth comes from the environment, never from URLs or files. */
public final class Git {

    private Git() {
    }

    /**
     * Environment that authenticates git against GitLab with the token from Settings, using git's
     * GIT_CONFIG_* variables (git 2.31+). Inherited by the harness, so the agent's own git calls work too.
     */
    public static void addAuthEnv(RunSpec spec, Map<String, String> env) {
        env.put("GIT_TERMINAL_PROMPT", "0");
        String token = System.getenv("GITLAB_TOKEN");
        String base = spec.gitlabBaseUrl();
        if (token == null || token.isBlank() || base == null || base.isBlank()) {
            return;
        }
        String url = base.endsWith("/") ? base : base + "/";
        String basic = Base64.getEncoder().encodeToString(("oauth2:" + token).getBytes(StandardCharsets.UTF_8));
        env.put("GIT_CONFIG_COUNT", "1");
        env.put("GIT_CONFIG_KEY_0", "http." + url + ".extraheader");
        env.put("GIT_CONFIG_VALUE_0", "Authorization: Basic " + basic);
    }

    public static ProcessRunner.Result git(Path dir, Map<String, String> env, String... args) {
        List<String> command = new ArrayList<>();
        command.add("git");
        command.addAll(List.of(args));
        return ProcessRunner.run(command, dir, env, 600, null);
    }

    public static ProcessRunner.Result cloneRepo(Path reposDir, Map<String, String> env, String url, String name) throws Exception {
        Files.createDirectories(reposDir);
        return git(reposDir, env, "clone", "--quiet", url, name);
    }

    public static boolean remoteHasBranch(Path repo, Map<String, String> env, String branch) {
        if (branch == null || branch.isBlank()) {
            return false;
        }
        ProcessRunner.Result r = git(repo, env, "ls-remote", "--heads", "origin", branch);
        return r.ok() && r.output().stream().anyMatch(l -> l.endsWith("refs/heads/" + branch));
    }

    /** Commit identity for agents that commit (the simulator; real harnesses use the same env). */
    public static void addIdentityEnv(Map<String, String> env) {
        env.putIfAbsent("GIT_AUTHOR_NAME", "AIDLC Build Agent");
        env.putIfAbsent("GIT_AUTHOR_EMAIL", "aidlc-agent@example.local");
        env.putIfAbsent("GIT_COMMITTER_NAME", "AIDLC Build Agent");
        env.putIfAbsent("GIT_COMMITTER_EMAIL", "aidlc-agent@example.local");
    }
}
