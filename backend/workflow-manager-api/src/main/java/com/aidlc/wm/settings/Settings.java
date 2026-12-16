package com.aidlc.wm.settings;

/** Stored settings, secrets included. Saved in data/settings.json on this machine only. */
public class Settings {

    public Byom byom = new Byom();
    public Jira jira = new Jira();
    public Gitlab gitlab = new Gitlab();
    public Harness harness = new Harness();
    public Workspace workspace = new Workspace();

    public static class Byom {
        public String baseUrl = "";
        public String model = "";
        public String apiKey = "";
    }

    public static class Jira {
        public String baseUrl = "";
        public String authType = "cloud";
        public String email = "";
        public String token = "";

        public boolean configured() {
            return baseUrl != null && !baseUrl.isBlank() && token != null && !token.isBlank();
        }
    }

    public static class Gitlab {
        public String baseUrl = "";
        public String token = "";
    }

    public static class Harness {
        public String defaultHarness = "opencode";
        public String opencodeCommand = "opencode";
        public String cursorCommand = "cursor-agent";
        public String claudeCommand = "claude";
        /** Model per harness when BYOM does not apply. Empty = the harness's own default. */
        public String opencodeModel = "";
        public String cursorModel = "";
        public String claudeModel = "";
    }

    public static class Workspace {
        public String root = "";
        public boolean keepWorkspace = false;
    }
}
