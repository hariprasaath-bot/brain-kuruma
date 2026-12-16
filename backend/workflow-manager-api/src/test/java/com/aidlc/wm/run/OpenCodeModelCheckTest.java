package com.aidlc.wm.run;

import com.aidlc.wm.settings.Settings;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OpenCodeModelCheckTest {

    @Test
    void freshInstallHasNoModel() {
        assertThat(RunService.openCodeModelProblem(new Settings())).contains("OpenCode has no model");
    }

    @Test
    void ownOpenCodeModelIsEnough() {
        Settings s = new Settings();
        s.harness.opencodeModel = "opencode/big-pickle";
        assertThat(RunService.openCodeModelProblem(s)).isNull();
    }

    @Test
    void gatewayNeedsAKey() {
        Settings s = new Settings();
        s.byom.baseUrl = "https://llm-gateway.example.com/v1";
        s.byom.model = "gpt-4.1";
        assertThat(RunService.openCodeModelProblem(s)).contains("no API key");
        s.byom.apiKey = "secret";
        assertThat(RunService.openCodeModelProblem(s)).isNull();
    }

    @Test
    void localEndpointMayRunWithoutAKey() {
        Settings s = new Settings();
        s.byom.baseUrl = "http://localhost:11434/v1";
        s.byom.model = "qwen2.5-coder";
        assertThat(RunService.openCodeModelProblem(s)).isNull();
        s.byom.baseUrl = "http://127.0.0.1:4000/v1";
        assertThat(RunService.openCodeModelProblem(s)).isNull();
    }

    @Test
    void halfFilledByomIsRejected() {
        Settings s = new Settings();
        s.byom.baseUrl = "https://llm-gateway.example.com/v1";
        assertThat(RunService.openCodeModelProblem(s)).contains("half filled in");
    }
}
