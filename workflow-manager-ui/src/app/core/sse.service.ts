import { Injectable, NgZone, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { ApiService } from './api.service';
import { RunEvent } from './models';

export type StreamState = 'connecting' | 'open' | 'reconnecting' | 'closed' | 'error';

export interface StreamMessage {
  kind: 'event' | 'state';
  event?: RunEvent;
  state?: StreamState;
}

const EVENT_NAME = 'run-event';
const MAX_RECONNECTS = 5;

/**
 * Wraps EventSource for `GET /api/runs/{id}/events`.
 * - Past events are replayed first by the server, so reconnects would duplicate: events are de-duplicated by `seq`.
 * - The stream is closed client-side on `run.finished` (otherwise EventSource would auto-reconnect and replay).
 */
@Injectable({ providedIn: 'root' })
export class SseService {
  private readonly api = inject(ApiService);
  private readonly zone = inject(NgZone);

  runEvents(runId: string): Observable<StreamMessage> {
    return new Observable<StreamMessage>((subscriber) => {
      let lastSeq = -1;
      let errors = 0;
      let finished = false;
      const emitState = (state: StreamState) => this.zone.run(() => subscriber.next({ kind: 'state', state }));

      emitState('connecting');
      const source = new EventSource(this.api.runEventsUrl(runId));

      source.onopen = () => {
        errors = 0;
        emitState('open');
      };

      const onMessage = (msg: MessageEvent<string>) => {
        let event: RunEvent;
        try {
          event = JSON.parse(msg.data) as RunEvent;
        } catch {
          event = { seq: lastSeq + 0.5, ts: new Date().toISOString(), type: 'raw', message: String(msg.data) };
        }
        if (typeof event.seq === 'number') {
          if (event.seq <= lastSeq) return;
          lastSeq = event.seq;
        }
        this.zone.run(() => subscriber.next({ kind: 'event', event }));
        if (event.type === 'run.finished') {
          finished = true;
          source.close();
          emitState('closed');
          this.zone.run(() => subscriber.complete());
        }
      };
      source.addEventListener(EVENT_NAME, onMessage as EventListener);
      // Be lenient with servers that send unnamed messages.
      source.onmessage = onMessage;

      source.onerror = () => {
        if (finished) return;
        errors++;
        if (source.readyState === EventSource.CLOSED || errors > MAX_RECONNECTS) {
          source.close();
          emitState('error');
          this.zone.run(() => subscriber.complete());
        } else {
          emitState('reconnecting');
        }
      };

      return () => source.close();
    });
  }
}
