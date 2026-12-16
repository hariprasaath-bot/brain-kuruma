package com.aidlc.core.pack;

import com.aidlc.core.Json;
import com.fasterxml.jackson.core.type.TypeReference;

import java.util.LinkedHashMap;
import java.util.Map;

/** A markdown file split into its YAML front matter and its body. */
public record FrontMatter(Map<String, Object> meta, String body) {

    public static FrontMatter parse(String text) {
        String normalized = text.replace("\r\n", "\n");
        if (!normalized.startsWith("---\n")) {
            return new FrontMatter(new LinkedHashMap<>(), normalized);
        }
        int end = normalized.indexOf("\n---", 4);
        if (end < 0) {
            return new FrontMatter(new LinkedHashMap<>(), normalized);
        }
        String yaml = normalized.substring(4, end);
        int bodyStart = normalized.indexOf('\n', end + 4);
        String body = bodyStart < 0 ? "" : normalized.substring(bodyStart + 1);
        try {
            Map<String, Object> meta = Json.YAML.readValue(yaml, new TypeReference<LinkedHashMap<String, Object>>() {
            });
            return new FrontMatter(meta == null ? new LinkedHashMap<>() : meta, body.stripLeading());
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid front matter: " + e.getMessage(), e);
        }
    }

    public String string(String key, String fallback) {
        Object value = meta.get(key);
        return value == null ? fallback : String.valueOf(value);
    }
}
