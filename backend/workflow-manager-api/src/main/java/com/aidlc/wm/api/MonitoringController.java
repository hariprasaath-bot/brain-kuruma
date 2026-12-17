package com.aidlc.wm.api;

import com.aidlc.wm.monitoring.Incident;
import com.aidlc.wm.monitoring.MonitoringService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** The Monitoring page: simulated telemetry, the monitoring agent and its incidents. */
@RestController
@RequestMapping("/api/monitoring")
public class MonitoringController {

    public record FaultRequest(String fault, String persona) {
    }

    public record StoryRequest(String projectKey, String title, String requirement, String persona) {
    }

    public record DecisionRequest(String persona, String reason) {
    }

    private final MonitoringService monitoring;

    public MonitoringController(MonitoringService monitoring) {
        this.monitoring = monitoring;
    }

    @GetMapping
    public Map<String, Object> overview() {
        return monitoring.overview();
    }

    @GetMapping("/apps/{name}")
    public Map<String, Object> app(@PathVariable String name) {
        return monitoring.appDetail(name);
    }

    /** Simulate a problem on an app (fault: http-5xx, memory, cpu, latency, health), or stop it (fault null). */
    @PostMapping("/apps/{name}/fault")
    public Map<String, Object> fault(@PathVariable String name, @RequestBody(required = false) FaultRequest body) {
        return monitoring.setFault(name, body == null ? null : body.fault(), body == null ? null : body.persona());
    }

    @GetMapping("/incidents/{id}")
    public Incident incident(@PathVariable String id) {
        return monitoring.get(id);
    }

    @PostMapping("/incidents/{id}/story")
    public Incident story(@PathVariable String id, @RequestBody StoryRequest body) {
        return monitoring.createStory(id, body.projectKey(), body.title(), body.requirement(), body.persona());
    }

    @PostMapping("/incidents/{id}/dismiss")
    public Incident dismiss(@PathVariable String id, @RequestBody(required = false) DecisionRequest body) {
        return monitoring.dismiss(id, body == null ? null : body.persona(), body == null ? null : body.reason());
    }

    @PostMapping("/incidents/{id}/triage")
    public Incident triage(@PathVariable String id) {
        return monitoring.retriage(id);
    }
}
