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

    @Test void refreshesTransportPositionAndStereoMeterSnapshot() throws Exception {
        var ready = new CountDownLatch(1);
        var position = new java.util.concurrent.atomic.AtomicLong();
        var controller = new DawPlaybackController(Runnable::run, state -> {
            if (state == DawPlaybackController.State.READY) ready.countDown();
        });
        controller.open(() -> new DawPlaybackController.Session() {
            @Override public void play() {}
            @Override public void pause() {}
            @Override public void stop() {}
            @Override public void seek(long frame) {}
            @Override public long positionFrames() { return position.get(); }
            @Override public long frameCount() { return 512; }
            @Override public StereoLevelMeter.Snapshot levels() {
                return new StereoLevelMeter.Snapshot(0.8, 0.6, 0.5, 0.4, 0.8, 0.6, false, 128);
            }
            @Override public void close() {}
        });
        assertTrue(ready.await(2, TimeUnit.SECONDS));
        position.set(128);
        controller.refreshMetrics();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (controller.metrics().positionFrames() != 128 && System.nanoTime() < deadline)
            Thread.sleep(5);
        assertEquals(128, controller.metrics().positionFrames());
        assertEquals(512, controller.metrics().frameCount());
        assertEquals(0.8, controller.metrics().levels().leftPeak());
        controller.close();
    }
    @Test void forwardsLoopRegionChangesAndPublishesThemInMetrics() throws Exception {
        var ready = new CountDownLatch(1);
        var loop = new java.util.concurrent.atomic.AtomicBoolean();
        var start = new java.util.concurrent.atomic.AtomicLong();
        var end = new java.util.concurrent.atomic.AtomicLong();
        var controller = new DawPlaybackController(Runnable::run, state -> {
            if (state == DawPlaybackController.State.READY) ready.countDown();
        });
        controller.open(() -> new DawPlaybackController.Session() {
            @Override public void play() {}
            @Override public void pause() {}
            @Override public void stop() {}
            @Override public void seek(long frame) {}
            @Override public long frameCount() { return 1000; }
            @Override public boolean isLoopEnabled() { return loop.get(); }
            @Override public long loopStartFrame() { return start.get(); }
            @Override public long loopEndFrame() { return end.get(); }
            @Override public void setLoopRegion(long first, long last) {
                start.set(first); end.set(last); loop.set(true);
            }
            @Override public void clearLoopRegion() { loop.set(false); }
            @Override public void close() {}
        });
        assertTrue(ready.await(2, TimeUnit.SECONDS));
        controller.setLoopRegion(100, 800);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (!controller.metrics().loopEnabled() && System.nanoTime() < deadline) Thread.sleep(5);
        assertTrue(controller.metrics().loopEnabled());
        assertEquals(100, controller.metrics().loopStartFrame());
        assertEquals(800, controller.metrics().loopEndFrame());
        controller.clearLoopRegion();
        deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (controller.metrics().loopEnabled() && System.nanoTime() < deadline) Thread.sleep(5);
        assertFalse(controller.metrics().loopEnabled());
        controller.close();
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
