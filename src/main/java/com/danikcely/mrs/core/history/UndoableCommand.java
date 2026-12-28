package com.danikcely.mrs.core.history;

/** A reversible user operation. Implementations should be atomic on failure. */
public interface UndoableCommand {
    String description();
    void execute();
    void undo();
}
