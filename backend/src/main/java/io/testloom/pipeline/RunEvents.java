package io.testloom.pipeline;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Pushes run progress to open browser tabs over server-sent events. */
@Component
public class RunEvents {

    private final Map<UUID, List<SseEmitter>> listeners = new ConcurrentHashMap<>();

    public SseEmitter subscribe(UUID run, RunStore.RunView current) {
        SseEmitter emitter = new SseEmitter(30 * 60 * 1000L);
        send(emitter, current);
        if (current.status() == RunStatus.RUNNING) {
            listeners.computeIfAbsent(run, k -> new CopyOnWriteArrayList<>()).add(emitter);
            emitter.onCompletion(() -> remove(run, emitter));
            emitter.onTimeout(() -> remove(run, emitter));
        } else {
            emitter.complete();
        }
        return emitter;
    }

    public void publish(RunStore.RunView view) {
        List<SseEmitter> list = listeners.getOrDefault(view.id(), List.of());
        list.forEach(e -> {
            send(e, view);
            if (view.status() != RunStatus.RUNNING) {
                e.complete();
            }
        });
        if (view.status() != RunStatus.RUNNING) {
            listeners.remove(view.id());
        }
    }

    private void remove(UUID run, SseEmitter emitter) {
        listeners.computeIfPresent(run, (k, list) -> {
            list.remove(emitter);
            return list.isEmpty() ? null : list;
        });
    }

    private static void send(SseEmitter emitter, RunStore.RunView view) {
        try {
            emitter.send(SseEmitter.event().name("run").data(view));
        } catch (IOException | IllegalStateException e) {
            emitter.completeWithError(e);
        }
    }
}
