package com.aidlc.wm.monitoring;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TriageScenariosTest {

    private static final TriageScenarios.Profile IOC = new TriageScenarios.Profile("BlockRule", "block rule",
            "expiresAt", "isActive", "the CTI feed sync", "firewall-manager", "POST /api/policies/push", "com.acme.iocblocking");

    private static TriageScenarios.Context context(String stack) {
        return new TriageScenarios.Context("ioc-blocking-service", stack, "/api/block-rules", IOC, "production",
                "High rate of 5xx responses", 17.5, 5, "%", 1200, 210, "200 x900, 500 x190", 30);
    }

    @Test
    void everyRuleGetsACompleteTriageForServicesAndUis() {
        for (String stack : List.of("spring-boot", "html")) {
            for (String signal : MonitoringService.FAULTS) {
                TriageScenarios.Scenario s = TriageScenarios.build(signal, context(stack));
                String what = signal + " on " + stack;
                assertThat(s.steps()).as(what).extracting(TriageScenarios.Step::kind)
                        .containsExactly("signal", "metrics", "logs", "changes", "code", "cause", "plan");
                assertThat(s.logs()).as(what).isNotEmpty();
                assertThat(s.rootCause()).as(what).isNotBlank();
                assertThat(s.fix()).as(what).isNotEmpty();
                assertThat(s.acceptance()).as(what).isNotEmpty();
                assertThat(s.plan()).as(what).isNotEmpty();
                assertThat(s.storyTitle()).as(what).isNotBlank();
            }
        }
    }

    @Test
    void textUsesTheAppsOwnNames() {
        TriageScenarios.Scenario s = TriageScenarios.build("http-5xx", context("spring-boot"));
        assertThat(s.storyTitle()).isEqualTo("Fix 500 errors when reading block rules with no expiresAt");
        assertThat(String.join(" ", s.fix())).contains("BlockRuleService").contains("a block rule").contains("the CTI feed sync");
        assertThat(String.join("\n", s.logs())).contains("com.acme.iocblocking.domain.BlockRule.isActive");
        assertThat(s.steps().get(1).text()).contains("since the signal started 30 s ago");

        TriageScenarios.Scenario slow = TriageScenarios.build("latency", context("spring-boot"));
        assertThat(slow.rootCause()).contains("firewall-manager");
        assertThat(String.join(" ", slow.logs())).contains("POST /api/policies/push");
    }
}
