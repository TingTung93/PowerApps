package org.medsupply;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

/** Serializes local database writes away from request and scanner threads. */
public final class AsyncProjectionDatabase implements AutoCloseable {
    private final LocalProjectionDatabase database;
    private final ExecutorService writer;
    private volatile String warning = "";
    private volatile boolean updating;
    private List<SupplyEvent> pendingEvents;
    private Projection pendingProjection;
    private ReorderAdvisor.Params pendingParams;
    private boolean closed;

    public AsyncProjectionDatabase(Path localRoot, String windowsAccount) {
        database = new LocalProjectionDatabase(localRoot, windowsAccount);
        writer = Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "medical-supply-local-database");
            thread.setDaemon(true);
            return thread;
        });
    }

    public synchronized void synchronize(List<SupplyEvent> events, Projection projection) {
        synchronize(events, projection, new ReorderAdvisor.Params(90, 7, 7, 28));
    }

    public synchronized void synchronize(List<SupplyEvent> events, Projection projection,
            ReorderAdvisor.Params params) {
        if (closed) return;
        pendingEvents = new ArrayList<SupplyEvent>(events);
        pendingProjection = projection;
        pendingParams = params;
        if (updating) return;
        updating = true;
        try {
            writer.submit(this::drain);
        } catch (RejectedExecutionException ex) {
            updating = false;
            warning = "Local inventory search will refresh when the app is restarted.";
        }
    }

    private void drain() {
        while (true) {
            List<SupplyEvent> events;
            Projection projection;
            ReorderAdvisor.Params params;
            synchronized (this) {
                events = pendingEvents;
                projection = pendingProjection;
                params = pendingParams;
                pendingEvents = null;
                pendingProjection = null;
                pendingParams = null;
            }
            try {
                synchronizeWithRetry(events, projection, params);
                warning = "";
            } catch (Exception ex) {
                warning = ex.getMessage() == null
                        ? "Local inventory search will rebuild automatically." : ex.getMessage();
            }
            synchronized (this) {
                if (pendingEvents == null) {
                    updating = false;
                    return;
                }
            }
        }
    }

    private void synchronizeWithRetry(List<SupplyEvent> events, Projection projection,
            ReorderAdvisor.Params params)
            throws Exception {
        Exception failure = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                database.synchronize(events, projection, params);
                return;
            } catch (Exception ex) {
                failure = ex;
                if (attempt < 2) Thread.sleep(attempt == 0 ? 250L : 1000L);
            }
        }
        throw failure;
    }

    public boolean updating() { return updating; }
    public String warning() { return warning; }
    public Path path() { return database.path(); }

    @Override public void close() {
        synchronized (this) { closed = true; }
        writer.shutdown();
        try {
            if (!writer.awaitTermination(5, TimeUnit.SECONDS)) writer.shutdownNow();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            writer.shutdownNow();
        }
    }
}
