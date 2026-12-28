package com.danikcely.mrs.audio;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class DawPlaybackControllerTest {
    @Test void serializesOpenPlaybackAndCloseCommands() throws Exception {
        var events = new java.util.concurrent.CopyOnWriteArrayList<String>();
        var states = new java.util.concurrent.CopyOnWriteArrayList<DawPlaybackController.State>();
        var ready = new CountDownLatch(1);
        var closed = new CountDownLatch(1);
        var controller = new DawPlaybackController(Runnable::run, state -> {
            states.add(state);
            if (state == DawPlaybackController.State.READY) ready.countDown();
            if (state == DawPlaybackController.State.CLOSED) closed.countDown();
        });
        controller.open(() -> new DawPlaybackController.Session() {
            @Override public void play() { events.add("play"); }
            @Override public void pause() { events.add("pause"); }
            @Override public void stop() { events.add("stop"); }
            @Override public void seek(long frame) { events.add("seek:" + frame); }
            @Override public void close() { events.add("close"); }
        });
        assertTrue(ready.await(2, TimeUnit.SECONDS));
        controller.play();
        controller.pause();
        controller.stop();
        controller.seek(512);
        controller.close();

        assertTrue(closed.await(2, TimeUnit.SECONDS));
        assertEquals(List.of("play", "pause", "stop", "seek:512", "close"), events);
        assertEquals(DawPlaybackController.State.CLOSED, states.getLast());
    }

    @Test void reportsFailedWhenSessionCannotOpen() throws Exception {
        var failed = new CountDownLatch(1);
        var controller = new DawPlaybackController(Runnable::run, state -> {
            if (state == DawPlaybackController.State.FAILED) failed.countDown();
        });
        controller.open(() -> { throw new IOException("device unavailable"); });
        assertTrue(failed.await(2, TimeUnit.SECONDS));
        controller.close();
    }

    @Test void closeDuringOpenClosesLateSession() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var sessionClosed = new CountDownLatch(1);
        var controller = new DawPlaybackController(Runnable::run, state -> {});
        controller.open(() -> {
            entered.countDown();
            try {
                if (!release.await(2, TimeUnit.SECONDS)) throw new IOException("test timeout");
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IOException(exception);
            }
            return new DawPlaybackController.Session() {
                @Override public void play() {}
                @Override public void pause() {}
                @Override public void stop() {}
                @Override public void seek(long frame) {}
                @Override public void close() { sessionClosed.countDown(); }
            };
        });
        assertTrue(entered.await(2, TimeUnit.SECONDS));
        controller.close();
        release.countDown();
        assertTrue(sessionClosed.await(2, TimeUnit.SECONDS));
    }
}
