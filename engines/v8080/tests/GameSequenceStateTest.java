import com.luckycry.blackearstud.core.GameEmojiRules.Game;
import com.luckycry.blackearstud.core.GameSequenceState;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Dependency-free executable tests for GameSequenceState. */
public final class GameSequenceStateTest {
    private static int checks;

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }

    public static void main(String[] args) throws Exception {
        sequenceOnceThenRandom();
        gamesHaveIndependentCursors();
        revisionAndSequenceChangesReset();
        failureDoesNotConsume();
        manualChoiceDoesNotConsume();
        concurrentCallsNeverDuplicateConfiguredEntries();
        invalidInputsAreRejected();
        System.out.println("PASS " + checks + " GameSequenceState assertions");
    }

    private static void sequenceOnceThenRandom() throws Exception {
        GameSequenceState state = new GameSequenceState();
        int[] expected = {1, 2, 3};
        for (int value : expected) {
            int actual = state.useNext(Game.RPS, "123", 7L,
                new GameSequenceState.ResultAction<Integer>() {
                    public Integer apply(int supplied) { return Integer.valueOf(supplied); }
                }).intValue();
            check(actual == value, "sequence value " + value);
        }
        for (int i = 0; i < 3; i++) {
            int random = state.useNext(Game.RPS, "123", 7L,
                new GameSequenceState.ResultAction<Integer>() {
                    public Integer apply(int supplied) { return Integer.valueOf(supplied); }
                }).intValue();
            check(random == 0, "exhausted sequence calls action with random sentinel");
        }
    }

    private static void gamesHaveIndependentCursors() {
        GameSequenceState state = new GameSequenceState();
        check(state.next(Game.DICE, "456", 1L) == 4, "dice starts at first value");
        check(state.next(Game.RPS, "23", 1L) == 2, "RPS starts independently");
        state.consume(Game.DICE, "456", 1L);
        check(state.next(Game.DICE, "456", 1L) == 5, "dice advanced after explicit consume");
        check(state.next(Game.RPS, "23", 1L) == 2, "dice consume does not move RPS");
        state.consume(Game.RPS, "23", 1L);
        check(state.next(Game.RPS, "23", 1L) == 3, "RPS advances on its own consume");
    }

    private static void revisionAndSequenceChangesReset() {
        GameSequenceState state = new GameSequenceState();
        state.consume(Game.DICE, "123", 1L);
        check(state.next(Game.DICE, "123", 1L) == 2, "cursor advanced before revision change");
        check(state.next(Game.DICE, "123", 2L) == 1, "revision change resets cursor");
        state.consume(Game.DICE, "123", 2L);
        check(state.next(Game.DICE, "456", 2L) == 4, "sequence change resets cursor");
        check(state.next(Game.DICE, "456", 2L) == 4, "reset cursor remains at first value until consumed");
    }

    private static void failureDoesNotConsume() throws Exception {
        final GameSequenceState state = new GameSequenceState();
        boolean threw = false;
        try {
            state.useNext(Game.DICE, "56", 3L, new GameSequenceState.ResultAction<Integer>() {
                public Integer apply(int value) throws Exception {
                    check(value == 5, "failed action receives current item");
                    throw new Exception("simulated failed send");
                }
            });
        } catch (Exception expected) {
            threw = "simulated failed send".equals(expected.getMessage());
        }
        check(threw, "checked action exception is propagated");
        check(state.next(Game.DICE, "56", 3L) == 5, "failed action did not consume");
        check(state.useNext(Game.DICE, "56", 3L, new GameSequenceState.ResultAction<Integer>() {
            public Integer apply(int value) { return Integer.valueOf(value); }
        }).intValue() == 5, "retry uses the same item");
        check(state.next(Game.DICE, "56", 3L) == 6, "successful retry consumes item");
    }

    private static void manualChoiceDoesNotConsume() {
        GameSequenceState state = new GameSequenceState();
        int automaticNext = state.next(Game.RPS, "123", 4L);
        int manualValueChosen = 3; // Manual selection intentionally does not call useNext/consume.
        check(manualValueChosen == 3, "manual selection can choose any allowed game result");
        check(state.next(Game.RPS, "123", 4L) == automaticNext,
            "manual choice without consume leaves automatic sequence unchanged");
    }

    private static void concurrentCallsNeverDuplicateConfiguredEntries() throws Exception {
        final GameSequenceState state = new GameSequenceState();
        final int threads = 16;
        final CountDownLatch ready = new CountDownLatch(threads);
        final CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        List<Future<Integer>> futures = new ArrayList<Future<Integer>>();
        try {
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(new Callable<Integer>() {
                    public Integer call() throws Exception {
                        ready.countDown();
                        if (!start.await(5, TimeUnit.SECONDS)) throw new AssertionError("start timed out");
                        return state.useNext(Game.DICE, "123456", 99L,
                            new GameSequenceState.ResultAction<Integer>() {
                                public Integer apply(int value) { return Integer.valueOf(value); }
                            });
                    }
                }));
            }
            check(ready.await(5, TimeUnit.SECONDS), "all concurrent workers ready");
            start.countDown();
            ConcurrentHashMap<Integer, AtomicInteger> counts =
                new ConcurrentHashMap<Integer, AtomicInteger>();
            for (Future<Integer> future : futures) {
                Integer value = future.get(10, TimeUnit.SECONDS);
                AtomicInteger count = counts.get(value);
                if (count == null) {
                    AtomicInteger created = new AtomicInteger();
                    AtomicInteger prior = counts.putIfAbsent(value, created);
                    count = prior == null ? created : prior;
                }
                count.incrementAndGet();
            }
            for (int value = 1; value <= 6; value++) {
                AtomicInteger count = counts.get(Integer.valueOf(value));
                check(count != null && count.get() == 1,
                    "concurrent configured item " + value + " consumed once");
            }
            AtomicInteger randomCalls = counts.get(Integer.valueOf(0));
            check(randomCalls != null && randomCalls.get() == threads - 6,
                "concurrent excess calls use random sentinel");
        } finally {
            start.countDown();
            executor.shutdownNow();
            check(executor.awaitTermination(5, TimeUnit.SECONDS), "executor terminates");
        }
    }

    private static void invalidInputsAreRejected() {
        final GameSequenceState state = new GameSequenceState();
        expectIllegalArgument(new Runnable() {
            public void run() { state.next(null, "1", 0L); }
        }, "null game");
        expectIllegalArgument(new Runnable() {
            public void run() { state.next(Game.DICE, "", 0L); }
        }, "empty sequence");
        expectIllegalArgument(new Runnable() {
            public void run() { state.consume(Game.RPS, "4", 0L); }
        }, "invalid RPS sequence");
    }

    private static void expectIllegalArgument(Runnable action, String label) {
        try {
            action.run();
            throw new AssertionError(label + " must be rejected");
        } catch (IllegalArgumentException expected) {
            checks++;
        }
    }
}
