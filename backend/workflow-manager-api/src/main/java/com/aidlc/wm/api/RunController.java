package com.aidlc.wm.api;

import com.aidlc.wm.run.Run;
import com.aidlc.wm.run.RunService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;

@RestController
@RequestMapping("/api/runs")
public class RunController {

    private final RunService runs;

    public RunController(RunService runs) {
        this.runs = runs;
    }

    @GetMapping("/{id}")
    public Run get(@PathVariable String id) {
        return runs.get(id);
    }

    @GetMapping(value = "/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(@PathVariable String id) {
        return runs.events(id);
    }

    @PostMapping("/{id}/cancel")
    public Run cancel(@PathVariable String id, @RequestBody(required = false) Map<String, String> body) {
        return runs.cancel(id, body == null ? null : body.get("persona"));
    }
}
