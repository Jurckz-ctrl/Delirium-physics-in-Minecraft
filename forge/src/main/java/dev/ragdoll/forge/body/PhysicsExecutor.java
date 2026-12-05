package dev.ragdoll.forge.body;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Parallelizes independent native body steps across worker threads while keeping Minecraft world access on the server thread.
 */
final class PhysicsExecutor {
    private static final int PARALLEL_THRESHOLD = 4;
    private static ExecutorService pool;

    private PhysicsExecutor() {}

    private static synchronized ExecutorService pool() {
        if (pool == null || pool.isShutdown()) {
            int workers = Math.max(2, Math.min(8, Runtime.getRuntime().availableProcessors() - 1));
            AtomicInteger id = new AtomicInteger(1);
            pool = Executors.newFixedThreadPool(workers, task -> {
                Thread thread = new Thread(task, "ActiveRagdoll-Physics-" + id.getAndIncrement());
                thread.setDaemon(true);
                return thread;
            });
        }
        return pool;
    }

    static void stepAll(List<Runnable> tasks) {
        int count = tasks.size();
        if (count < PARALLEL_THRESHOLD) {
            for (int i = 0; i < count; i++) tasks.get(i).run();
            return;
        }
        ExecutorService exec = pool();
        int maxWorkers = Math.max(2, Math.min(8, Runtime.getRuntime().availableProcessors() - 1));
        int slices = Math.min(maxWorkers, count);
        int per = (count + slices - 1) / slices;
        List<Future<?>> futures = new ArrayList<>(slices - 1);
        for (int s = 1; s < slices; s++) {
            int from = s * per;
            if (from >= count) break;
            int to = Math.min(count, from + per);
            futures.add(exec.submit(() -> runRange(tasks, from, to)));
        }
        // Run the first slice inline on the server thread instead of letting it sit idle waiting.
        runRange(tasks, 0, Math.min(count, per));
        for (int i = 0; i < futures.size(); i++) {
            try {
                futures.get(i).get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted during parallel physics step", e);
            } catch (ExecutionException e) {
                if (e.getCause() instanceof RuntimeException runtime) throw runtime;
                throw new IllegalStateException("Parallel physics step failed", e.getCause());
            }
        }
    }

    private static void runRange(List<Runnable> tasks, int from, int to) {
        for (int i = from; i < to; i++) tasks.get(i).run();
    }

    static synchronized void shutdown() {
        if (pool != null) {
            pool.shutdownNow();
            pool = null;
        }
    }
}
