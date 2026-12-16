package com.aidlc.wm.settings;

import com.aidlc.core.Json;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Checks an OpenAI-compatible endpoint by listing its models. */
@Component
public class ModelClient {

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public Map<String, Object> test(Settings.Byom byom) {
        if (byom.baseUrl == null || byom.baseUrl.isBlank()) {
            return Map.of("ok", false, "message", "Set the OpenAI-compatible base URL first");
        }
        try {
            HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(byom.baseUrl + "/models")).timeout(Duration.ofSeconds(10));
            if (byom.apiKey != null && !byom.apiKey.isBlank()) {
                req.header("Authorization", "Bearer " + byom.apiKey);
            }
            HttpResponse<String> response = http.send(req.GET().build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                return Map.of("ok", false, "message", "HTTP " + response.statusCode() + " from " + byom.baseUrl + "/models");
            }
            JsonNode data = Json.MAPPER.readTree(response.body()).path("data");
            List<String> ids = new ArrayList<>();
            data.forEach(m -> ids.add(m.path("id").asText()));
            boolean found = byom.model == null || byom.model.isBlank() || ids.contains(byom.model);
            String message = ids.size() + " models listed"
                    + (found ? "" : "; \"" + byom.model + "\" is not one of them");
            return Map.of("ok", found, "message", message, "models", ids);
        } catch (Exception e) {
            return Map.of("ok", false, "message", "Cannot reach " + byom.baseUrl + ": " + e.getClass().getSimpleName()
                    + (e.getMessage() == null ? "" : " " + e.getMessage()));
        }
    }
}
