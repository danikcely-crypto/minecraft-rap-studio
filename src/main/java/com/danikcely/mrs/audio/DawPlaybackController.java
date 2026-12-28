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
        @Override void close();
    }

    @FunctionalInterface
    public interface SessionFactory {
        Session open() throws IOException;
    }

    private final ExecutorService worker;
    private final Executor callbackExecutor;
    private final Consumer<State> stateListener;
    private final AtomicBoolean closeRequested = new AtomicBoolean();
    private volatile State state = State.IDLE;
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
                publish(State.STOPPED);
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
                publish(State.PAUSED);
            } catch (RuntimeException exception) {
                publish(State.FAILED);
            }
        });
    }

    public State state() { return state; }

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
