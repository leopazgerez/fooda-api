package com.fooda.api.e2e;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;

/** Fires n calls at the same instant from n threads. */
final class Concurrently {

    private Concurrently() {}

    static List<Api.Response> run(int n, IntFunction<Api.Response> call) {
        ExecutorService pool = Executors.newFixedThreadPool(n);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Api.Response>> futures = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                int idx = i;
                futures.add(pool.submit(() -> {
                    start.await();
                    return call.apply(idx);
                }));
            }
            start.countDown();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
            List<Api.Response> out = new ArrayList<>();
            for (Future<Api.Response> f : futures) {
                out.add(f.get(Math.max(1, deadline - System.nanoTime()), TimeUnit.NANOSECONDS));
            }
            return out;
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new AssertionError("concurrent call failed: " + e, e);
        } finally {
            pool.shutdownNow();
        }
    }

    static void noServerErrors(List<Api.Response> rs) {
        List<String> bad = rs.stream().filter(r -> r.status() >= 500).map(r -> r.status() + " " + r.raw()).toList();
        if (!bad.isEmpty()) throw new AssertionError("server errors: " + bad);
    }
}
