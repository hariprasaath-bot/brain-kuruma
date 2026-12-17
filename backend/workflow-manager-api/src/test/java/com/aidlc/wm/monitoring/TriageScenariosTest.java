package com.aidlc.wm.monitoring;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TriageScenariosTest {

    private static TriageScenarios.Context context(String stack) {
        return new TriageScenarios.Context("demo-orders-service", stack, "/api/orders", "Order", "production",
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
        assertThat(s.storyTitle()).contains("orders");
        assertThat(String.join(" ", s.fix())).contains("OrderService").contains("an order");
        assertThat(s.steps().get(1).text()).contains("since the signal started 30 s ago");
    }
}
