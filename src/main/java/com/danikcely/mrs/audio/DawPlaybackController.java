package com.danikcely.mrs.audio;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Serializes expensive session creation and device operations away from the Minecraft client thread.
 * State notifications are dispatched through the supplied callback executor.
 */
public final class DawPlaybackController implements AutoCloseable {
    public enum State { IDLE, OPENING, READY, PLAYING, PAUSED, STOPPED, FAILED, CLOSED }

    public interface Session extends AutoCloseable {
        void play();
        void pause();
        void stop();
        void seek(long frame);
        default long positionFrames() { return 0L; }
        default long frameCount() { return 0L; }
        default StereoLevelMeter.Snapshot levels() { return StereoLevelMeter.Snapshot.silence(); }
        default boolean isLoopEnabled() { return false; }
        default long loopStartFrame() { return 0L; }
        default long loopEndFrame() { return 0L; }
        default void setLoopRegion(long startFrame, long endFrame) {}
        default void clearLoopRegion() {}
        @Override void close();
    }

    public record Metrics(long positionFrames, long frameCount, StereoLevelMeter.Snapshot levels,
                          boolean loopEnabled, long loopStartFrame, long loopEndFrame) {
        public Metrics {
            if (positionFrames < 0 || frameCount < 0)
                throw new IllegalArgumentException("Transport metrics cannot be negative.");
            Objects.requireNonNull(levels, "levels");
        }
        public static Metrics empty() {
            return new Metrics(0, 0, StereoLevelMeter.Snapshot.silence(), false, 0, 0);
        }
    }

    @FunctionalInterface
    public interface SessionFactory {
        Session open() throws IOException;
    }

    private final ExecutorService worker;
    private final Executor callbackExecutor;
    private final Consumer<State> stateListener;
    private final AtomicBoolean closeRequested = new AtomicBoolean();
    private final AtomicBoolean metricsRefreshQueued = new AtomicBoolean();
    private volatile State state = State.IDLE;
    private volatile Metrics metrics = Metrics.empty();
    private Session session;

    public DawPlaybackController(Executor callbackExecutor, Consumer<State> stateListener) {
        this(Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "MRS-Playback-Control");
            thread.setDaemon(true);
            return thread;
        }), callbackExecutor, stateListener);
    }

    DawPlaybackController(ExecutorService worker, Executor callbackExecutor, Consumer<State> stateListener) {
        this.worker = Objects.requireNonNull(worker, "worker");
        this.callbackExecutor = Objects.requireNonNull(callbackExecutor, "callbackExecutor");
        this.stateListener = Objects.requireNonNull(stateListener, "stateListener");
    }

    public void open(SessionFactory factory) {
        Objects.requireNonNull(factory, "factory");
        enqueue(() -> {
            if (session != null) session.close();
            session = null;
            publish(State.OPENING);
            try {
                Session opened = factory.open();
                if (closeRequested.get()) {
                    opened.close();
                    publish(State.CLOSED);
                    return;
                }
                session = opened;
                captureMetrics();
                publish(State.READY);
            } catch (IOException | RuntimeException exception) {
                publish(State.FAILED);
            }
        });
    }

    public void play() {
        enqueue(() -> {
            if (session == null) return;
            try {
                session.play();
                captureMetrics();
                publish(State.PLAYING);
            } catch (RuntimeException exception) {
                publish(State.FAILED);
            }
        });
    }

    public void pause() {
        enqueue(() -> {
            if (session == null) return;
            try {
                session.pause();
                captureMetrics();
                publish(State.PAUSED);
            } catch (RuntimeException exception) {
                publish(State.FAILED);
            }
        });
    }

    public void stop() {
        enqueue(() -> {
            if (session == null) return;
            try {
                session.stop();
                captureMetrics();
                publish(State.STOPPED);
            } catch (RuntimeException exception) {
                publish(State.FAILED);
            }
        });
    }

    public void setLoopRegion(long startFrame, long endFrame) {
        if (startFrame < 0 || endFrame <= startFrame)
            throw new IllegalArgumentException("Loop region must be a non-empty positive range.");
        enqueue(() -> {
            if (session == null) return;
            try {
                session.setLoopRegion(startFrame, endFrame);
                captureMetrics();
            } catch (RuntimeException exception) {
                publish(State.FAILED);
            }
        });
    }

    public void clearLoopRegion() {
        enqueue(() -> {
            if (session == null) return;
            try {
                session.clearLoopRegion();
                captureMetrics();
            } catch (RuntimeException exception) {
                publish(State.FAILED);
            }
        });
    }

    public void seek(long frame) {
        if (frame < 0) throw new IllegalArgumentException("Frame position cannot be negative.");
        enqueue(() -> {
            if (session == null) return;
            try {
                session.seek(frame);
                captureMetrics();
                publish(State.PAUSED);
            } catch (RuntimeException exception) {
                publish(State.FAILED);
            }
        });
    }

    public State state() { return state; }
    public Metrics metrics() { return metrics; }

    /** Requests a fresh transport/meter snapshot without touching the audio render thread. */
    public void refreshMetrics() {
        if (!metricsRefreshQueued.compareAndSet(false, true)) return;
        enqueue(() -> {
            try {
                captureMetrics();
            } finally {
                metricsRefreshQueued.set(false);
            }
        });
    }

    private void captureMetrics() {
        if (session == null) {
            metrics = Metrics.empty();
            return;
        }
        metrics = new Metrics(session.positionFrames(), session.frameCount(), session.levels(),
                session.isLoopEnabled(), session.loopStartFrame(), session.loopEndFrame());
    }

    private void enqueue(Runnable action) {
        if (closeRequested.get()) return;
        try {
            worker.execute(action);
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            // Close raced with a UI command; the controller is already shutting down.
        }
    }

    private void publish(State next) {
        state = next;
        callbackExecutor.execute(() -> stateListener.accept(next));
    }

    @Override
    public void close() {
        if (!closeRequested.compareAndSet(false, true)) return;
        try {
            worker.execute(() -> {
                try {
                    if (session != null) session.close();
                } finally {
                    session = null;
                    metrics = Metrics.empty();
                    state = State.CLOSED;
                    callbackExecutor.execute(() -> stateListener.accept(State.CLOSED));
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            // Worker was already shut down.
        } finally {
            worker.shutdown();
        }
    }
}
