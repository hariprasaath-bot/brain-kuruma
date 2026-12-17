package com.aidlc.wm.team;

/** One person on the team. {@code role} is a persona id (developer, qa, ...). */
public class TeamMember {
    public String name;
    public String email;
    public String role = "developer";
    /** Inactive members (on leave, moved team) are kept but never assigned. */
    public boolean active = true;
}
