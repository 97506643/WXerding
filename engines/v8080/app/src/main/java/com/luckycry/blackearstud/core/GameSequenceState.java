package com.luckycry.blackearstud.core;

import com.luckycry.blackearstud.core.GameEmojiRules.Game;

import java.util.EnumMap;
import java.util.Map;

/** Thread-safe, per-game cursor state for configured dice and RPS sequences. */
public final class GameSequenceState {
    /** Action executed while the sequence state lock is held. Return normally to consume. */
    public interface ResultAction<T> {
        T apply(int value) throws Exception;
    }

    private static final class Cursor {
        String sequence;
        long revision;
        int index;
        boolean initialized;
    }

    private final Map<Game, Cursor> cursors = new EnumMap<Game, Cursor>(Game.class);

    public GameSequenceState() {
        for (Game game : Game.values()) cursors.put(game, new Cursor());
    }

    /**
     * Peeks at the current configured result without advancing the cursor.
     * Returns 0 when the valid configured sequence is exhausted.
     */
    public synchronized int next(Game game, String sequence, long revision) {
        Cursor cursor = cursor(game, sequence, revision);
        return cursor.index < sequence.length() ? sequence.charAt(cursor.index) - '0' : 0;
    }

    /**
     * Consumes the current configured result, if any. Calling this separately
     * from next() lets callers decide when their operation has actually succeeded.
     */
    public synchronized void consume(Game game, String sequence, long revision) {
        Cursor cursor = cursor(game, sequence, revision);
        if (cursor.index < sequence.length()) cursor.index++;
    }

    /**
     * Runs the action with the current value (or 0 for random after exhaustion)
     * while holding the state lock. A normal return consumes one configured item;
     * any thrown exception leaves the cursor unchanged.
     */
    public synchronized <T> T useNext(Game game, String sequence, long revision,
                                       ResultAction<T> action) throws Exception {
        if (action == null) throw new IllegalArgumentException("action must not be null");
        int value = next(game, sequence, revision);
        T result = action.apply(value);
        if (value != 0) consume(game, sequence, revision);
        return result;
    }

    private Cursor cursor(Game game, String sequence, long revision) {
        if (game == null) throw new IllegalArgumentException("game must not be null");
        if (!GameEmojiRules.validSequence(game, sequence)) {
            throw new IllegalArgumentException("invalid " + game + " sequence");
        }
        Cursor cursor = cursors.get(game);
        if (!cursor.initialized || cursor.revision != revision
                || !cursor.sequence.equals(sequence)) {
            cursor.sequence = sequence;
            cursor.revision = revision;
            cursor.index = 0;
            cursor.initialized = true;
        }
        return cursor;
    }
}
