package com.aidlc.wm.api;

import com.aidlc.wm.team.TeamMember;
import com.aidlc.wm.team.TeamService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/team")
public class TeamController {

    private final TeamService team;

    public TeamController(TeamService team) {
        this.team = team;
    }

    @GetMapping
    public List<TeamMember> list() {
        return team.members();
    }

    /** Replaces the whole list (the Team page saves it as one form). */
    @PutMapping
    public List<TeamMember> replace(@RequestBody List<TeamMember> members) {
        return team.replace(members);
    }
}
