package com.aidlc.wm.run;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.List;

/** Live fan-out of one run's events: replay what happened so far, then stream new events. */
class RunChannel {

    private final List<JsonNode> events = new ArrayList<>();
    private final List<SseEmitter> emitters = new java.util.concurrent.CopyOnWriteArrayList<>();
    private boolean finished;

    synchronized void add(JsonNode event) {
        events.add(event);
        for (SseEmitter emitter : emitters) {
            if (!send(emitter, event)) {
                emitters.remove(emitter);
            }
        }
    }

    synchronized void finish() {
        finished = true;
        emitters.forEach(SseEmitter::complete);
        emitters.clear();
    }

    synchronized long lastSeq() {
        return events.isEmpty() ? 0 : events.get(events.size() - 1).path("seq").asLong(events.size());
    }

    synchronized boolean finished() {
        return finished;
    }

    synchronized void subscribe(SseEmitter emitter) {
        for (JsonNode event : events) {
            if (!send(emitter, event)) {
                return;
            }
        }
        if (finished) {
            emitter.complete();
        } else {
            emitters.add(emitter);
            emitter.onCompletion(() -> remove(emitter));
            emitter.onTimeout(() -> remove(emitter));
            emitter.onError(e -> remove(emitter));
        }
    }

    private void remove(SseEmitter emitter) {
        emitters.remove(emitter);
    }

    private static boolean send(SseEmitter emitter, JsonNode event) {
        try {
            emitter.send(SseEmitter.event().name("run-event").id(event.path("seq").asText())
                    .data(event.toString(), MediaType.APPLICATION_JSON));
            return true;
        } catch (Exception e) {
            emitter.completeWithError(e);
            return false;
        }
    }
}
