package com.danikcely.mrs.core.history;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;

/** Bounded, synchronized undo/redo history for editor commands. */
public final class CommandHistory {
    private final int capacity;
    private final Deque<UndoableCommand> undo = new ArrayDeque<>();
    private final Deque<UndoableCommand> redo = new ArrayDeque<>();

    public CommandHistory() { this(500); }
    public CommandHistory(int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("Capacity must be positive.");
        this.capacity = capacity;
    }
    public synchronized void execute(UndoableCommand command) {
        Objects.requireNonNull(command, "command");
        command.execute();
        undo.addLast(command);
        while (undo.size() > capacity) undo.removeFirst();
        redo.clear();
    }
    public synchronized boolean canUndo() { return !undo.isEmpty(); }
    public synchronized boolean canRedo() { return !redo.isEmpty(); }
    public synchronized String undoDescription() { return undo.isEmpty() ? null : undo.peekLast().description(); }
    public synchronized String redoDescription() { return redo.isEmpty() ? null : redo.peekLast().description(); }
    public synchronized void undo() {
        if (undo.isEmpty()) return;
        UndoableCommand command = undo.peekLast();
        command.undo();
        undo.removeLast();
        redo.addLast(command);
    }
    public synchronized void redo() {
        if (redo.isEmpty()) return;
        UndoableCommand command = redo.peekLast();
        command.execute();
        redo.removeLast();
        undo.addLast(command);
        while (undo.size() > capacity) undo.removeFirst();
    }
    public synchronized void clear() { undo.clear(); redo.clear(); }
}
