package org.cloudbus.cloudsim.core;

import org.cloudbus.cloudsim.Log;
import org.junit.jupiter.api.Test;

import java.util.Calendar;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** An event sent to an entity that has already shut down is dropped instead of crashing the simulation. */
class EventsToFinishedEntitiesTest {

    private enum Tag implements CloudSimTags {
        PING
    }

    private static final class Sink extends SimEntity {
        int received;

        Sink(String name) {
            super(name);
        }

        @Override
        public void startEntity() {
        }

        @Override
        public void processEvent(SimEvent ev) {
            received++;
        }
    }

    private static final class Source extends SimEntity {
        private final Sink sink;

        Source(String name, Sink sink) {
            super(name);
            this.sink = sink;
        }

        @Override
        public void startEntity() {
            send(sink.getId(), 1.0, Tag.PING);       // delivered while the sink is alive
            schedule(getId(), 2.0, Tag.PING);
        }

        @Override
        public void processEvent(SimEvent ev) {
            sink.shutdownEntity();                   // the sink finishes early, as a broker does
            send(sink.getId(), 1.0, Tag.PING);       // this one arrives after the shutdown
        }
    }

    @Test
    void eventsForAShutDownEntityAreDropped() {
        boolean wasDisabled = Log.isDisabled();
        Log.setDisabled(true);
        try {
            CloudSim.init(1, Calendar.getInstance(), false);
            Sink sink = new Sink("Sink");
            new Source("Source", sink);
            double end = assertDoesNotThrow(CloudSim::startSimulation);
            CloudSim.stopSimulation();
            assertEquals(1, sink.received);
            assertEquals(3.0, end, 1e-9);                // the dropped event still advanced the clock
        } finally {
            Log.setDisabled(wasDisabled);
        }
    }
}
