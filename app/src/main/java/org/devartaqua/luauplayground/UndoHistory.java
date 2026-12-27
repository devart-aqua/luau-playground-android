package org.devartaqua.luauplayground;

import java.util.ArrayList;

final class UndoHistory {
    private static final int MAX_STATES = 60;
    private final ArrayList<String> states = new ArrayList<>();
    private int cursor;

    UndoHistory(String initial) {
        states.add(initial);
    }

    void reset(String initial) {
        states.clear();
        states.add(initial);
        cursor = 0;
    }

    void record(String source) {
        if (states.get(cursor).equals(source)) {
            return;
        }
        while (states.size() > cursor + 1) {
            states.remove(states.size() - 1);
        }
        states.add(source);
        if (states.size() > MAX_STATES) {
            states.remove(0);
        }
        cursor = states.size() - 1;
    }

    String undo() {
        if (cursor == 0) {
            return null;
        }
        return states.get(--cursor);
    }

    String redo() {
        if (cursor + 1 >= states.size()) {
            return null;
        }
        return states.get(++cursor);
    }
}
