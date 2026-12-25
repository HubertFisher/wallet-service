package io.github.hubertfisher.wallet;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Starts tasks simultaneously to provoke race conditions. */
public final class ConcurrentTasks {

    private ConcurrentTasks() {
    }

    /** Runs each task in its own thread and returns the results in task order. */
    public static <T> List<T> runAll(List<Callable<T>> tasks) throws Exception {
        var start = new CyclicBarrier(tasks.size());
        List<Future<T>> futures = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(tasks.size())) {
            for (var task : tasks) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
        }

        List<T> results = new ArrayList<>();
        for (var future : futures) {
            results.add(future.get());
        }
        return results;
    }
}
