package com.aidlc.wm.api;

import com.aidlc.wm.demo.DemoResetService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/demo")
public class DemoController {

    private final DemoResetService reset;

    public DemoController(DemoResetService reset) {
        this.reset = reset;
    }

    /** What "Reset demo" would remove. */
    @GetMapping("/reset")
    public Map<String, Object> preview() {
        return reset.preview();
    }

    /** Remove all workflows, runs, workspaces and UAT apps, and re-create the sample git remotes. Settings stay. */
    @PostMapping("/reset")
    public Map<String, Object> reset() {
        return reset.reset();
    }
}
