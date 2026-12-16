package com.aidlc.wm.api;

import com.aidlc.core.pack.PackModel.AgentDef;
import com.aidlc.core.pack.PackModel.Persona;
import com.aidlc.core.pack.PackModel.Phase;
import com.aidlc.wm.pack.PackService;
import com.aidlc.wm.run.HarnessService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class MetaController {

    private final PackService packs;
    private final HarnessService harnesses;

    public MetaController(PackService packs, HarnessService harnesses) {
        this.packs = packs;
        this.harnesses = harnesses;
    }

    @GetMapping("/personas")
    public List<Persona> personas() {
        return packs.pack().personas();
    }

    @GetMapping("/lifecycle")
    public List<Phase> lifecycle() {
        return packs.pack().phases();
    }

    @GetMapping("/agents")
    public List<Map<String, Object>> agents() {
        return packs.pack().agents().values().stream().map(MetaController::agent).toList();
    }

    @GetMapping("/harnesses")
    public List<Map<String, Object>> harnesses() {
        return harnesses.list();
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of("status", "UP", "pack", packs.pack().name() + " " + packs.pack().version());
    }

    static Map<String, Object> agent(AgentDef a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", a.id());
        m.put("name", a.name());
        m.put("description", a.description());
        m.put("persona", a.persona());
        m.put("phase", a.phase());
        m.put("skills", a.skills());
        m.put("rules", a.rules());
        m.put("outputs", a.outputs());
        m.put("icon", a.icon());
        m.put("path", a.path());
        return m;
    }
}
