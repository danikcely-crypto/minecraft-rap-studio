package com.danikcely.mrs.core.history;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CommandHistoryTest {
    private static final class CounterCommand implements UndoableCommand {
        private final int[] value;
        CounterCommand(int[] value) { this.value = value; }
        public String description() { return "increment"; }
        public void execute() { value[0]++; }
        public void undo() { value[0]--; }
    }
    @Test void supportsExecuteUndoRedo() {
        int[] value = {0};
        var history = new CommandHistory();
        history.execute(new CounterCommand(value));
        assertEquals(1, value[0]);
        history.undo();
        assertEquals(0, value[0]);
        history.redo();
        assertEquals(1, value[0]);
    }
    @Test void newCommandClearsRedoStack() {
        int[] value = {0};
        var history = new CommandHistory();
        history.execute(new CounterCommand(value));
        history.undo();
        history.execute(new CounterCommand(value));
        assertFalse(history.canRedo());
    }
}
