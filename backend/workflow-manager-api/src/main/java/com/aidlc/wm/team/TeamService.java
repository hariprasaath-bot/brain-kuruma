package com.aidlc.wm.team;

import com.aidlc.core.FileUtil;
import com.aidlc.core.Json;
import com.aidlc.wm.api.ApiException;
import com.aidlc.wm.config.AppPaths;
import com.aidlc.wm.pack.PackService;
import com.fasterxml.jackson.core.type.TypeReference;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The team in data/team.json. Reset demo keeps it. Stories are assigned to its active developers:
 * the one with the fewest open stories, ties going to whoever is listed first.
 */
@Service
public class TeamService {

    public static final String DEVELOPER = "developer";

    private final Path file;
    private final PackService packs;
    private List<TeamMember> members;

    public TeamService(AppPaths paths, PackService packs) throws Exception {
        this.file = paths.dataDir().resolve("team.json");
        this.packs = packs;
        this.members = Files.exists(file)
                ? Json.MAPPER.readValue(file.toFile(), new TypeReference<List<TeamMember>>() { })
                : new ArrayList<>();
    }

    public synchronized List<TeamMember> members() {
        return List.copyOf(members);
    }

    public synchronized List<TeamMember> replace(List<TeamMember> update) {
        Set<String> roles = new HashSet<>();
        packs.pack().personas().forEach(p -> roles.add(p.id()));
        Set<String> emails = new HashSet<>();
        List<TeamMember> clean = new ArrayList<>();
        for (TeamMember m : update == null ? List.<TeamMember>of() : update) {
            String name = m.name == null ? "" : m.name.trim();
            String email = m.email == null ? "" : m.email.trim().toLowerCase(Locale.ROOT);
            if (name.isEmpty() && email.isEmpty()) {
                continue; // an empty row left in the form
            }
            if (name.isEmpty()) {
                throw ApiException.badRequest("Every team member needs a name (" + email + ")");
            }
            if (!email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
                throw ApiException.badRequest("\"" + email + "\" is not an email address (" + name + ")");
            }
            if (!emails.add(email)) {
                throw ApiException.badRequest(email + " is listed twice");
            }
            String role = m.role == null || m.role.isBlank() ? DEVELOPER : m.role.trim();
            if (!roles.contains(role)) {
                throw ApiException.badRequest("Unknown role " + role + " for " + name);
            }
            TeamMember c = new TeamMember();
            c.name = name;
            c.email = email;
            c.role = role;
            c.active = m.active;
            clean.add(c);
        }
        members = clean;
        FileUtil.write(file, Json.pretty(members));
        return members();
    }

    public synchronized Optional<TeamMember> byEmail(String email) {
        return members.stream().filter(m -> m.email.equalsIgnoreCase(email == null ? "" : email.trim())).findFirst();
    }

    /** The active developer with the fewest open stories (load: email → open stories). */
    public synchronized Optional<TeamMember> pickDeveloper(Map<String, Integer> load) {
        List<TeamMember> devs = members.stream().filter(m -> m.active && DEVELOPER.equals(m.role)).toList();
        return devs.stream().min(Comparator.comparingInt(m -> load.getOrDefault(m.email, 0)));
    }
}
