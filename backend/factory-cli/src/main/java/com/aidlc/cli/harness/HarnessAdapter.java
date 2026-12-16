package com.aidlc.cli.harness;

import com.aidlc.cli.RunContext;

import java.util.List;

/**
 * One adapter per harness. The pack stays neutral; the adapter compiles it into the harness's
 * native files, runs the harness unattended, and maps its output to normalised run events.
 */
public interface HarnessAdapter {

    String id();

    /** Write the harness's native config into the workspace. Returns the files written (relative paths). */
    List<String> compile(RunContext ctx) throws Exception;

    /** Run the agent to completion and return the exit code. */
    int execute(RunContext ctx) throws Exception;
}
