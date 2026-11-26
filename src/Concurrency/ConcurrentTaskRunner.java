package Concurrency;

import Exceptions.RescueSystemException;
import Model.RescueIncident;
import Model.RescueTeam;
import Service.IncidentManager;
import Service.PriorityCalculator;
import Service.TeamMatcher;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Owns the thread pool and runs the three concurrent jobs from brief 7:
 *   a) processIncomingReports() - one ReportProcessor per incoming report
 *   b) assessPriorities()       - one PriorityTask per incident
 *   c) searchTeams()            - one TeamSearchTask per pending incident
 *
 * Each job submits all its tasks, keeps the Futures, then waits for every one.
 * A failed task never stops the others: its error is collected and the batch carries on.
 *
 * One fixed pool is created once and reused by every job, because creating threads is slow.
 * Call shutdown() when the program exits.
 */
public class ConcurrentTaskRunner implements AutoCloseable {
    public static final int DEFAULT_THREAD_COUNT = 4;
    private static final long TASK_TIMEOUT_SECONDS = 30;     // longest wait for a single task
    private static final long SHUTDOWN_TIMEOUT_SECONDS = 10; // longest wait for running tasks on exit
    private static final String THREAD_NAME_PREFIX = "rescue-worker-";
    private static final String COMMENT_PREFIX = "#";
    private static final String BYTE_ORDER_MARK = "﻿";

    private final ExecutorService executor;
    private final int threadCount;
    private final IncidentManager incidentManager;
    private final PriorityCalculator priorityCalculator;
    private final TeamMatcher teamMatcher;

    public ConcurrentTaskRunner(IncidentManager incidentManager, PriorityCalculator priorityCalculator,
                                TeamMatcher teamMatcher) {
        this(incidentManager, priorityCalculator, teamMatcher, DEFAULT_THREAD_COUNT);
    }

    // Constructor overloading: the thread count can be changed.
    public ConcurrentTaskRunner(IncidentManager incidentManager, PriorityCalculator priorityCalculator,
                                TeamMatcher teamMatcher, int threadCount) {
        if (incidentManager == null || priorityCalculator == null || teamMatcher == null) {
            throw new IllegalArgumentException("IncidentManager, PriorityCalculator and TeamMatcher are required");
        }
        if (threadCount < 1) {
            throw new IllegalArgumentException("Thread count must be at least 1, but got " + threadCount);
        }
        this.incidentManager = incidentManager;
        this.priorityCalculator = priorityCalculator;
        this.teamMatcher = teamMatcher;
        this.threadCount = threadCount;
        this.executor = Executors.newFixedThreadPool(threadCount, namedThreadFactory());
    }

    // ---- Process Incoming Reports Concurrently ----
    // Reads every report in the file and processes them in parallel.
    public BatchResult<RescueIncident> processIncomingReports(Path file)
            throws IOException, RescueSystemException {
        if (file == null) {
            throw new IOException("No incoming reports file was given.");
        }
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        return processIncomingReports(lines, file.getFileName().toString());
    }

    /**
     * Processes report lines in parallel. The header, blank lines and '#' comments are skipped.
     * Line numbers in error messages match the file.
     *
     * Note: results come back in file order, but IDs are given in the order threads reach
     * IdGenerator, so line 3 may get INC-0002 and line 2 INC-0003. Every ID is still unique.
     */
    public BatchResult<RescueIncident> processIncomingReports(List<String> lines, String sourceName)
            throws RescueSystemException {
        ensureRunning();
        long start = System.currentTimeMillis();
        System.out.println("Processing incoming reports on " + threadCount + " threads...");

        List<ReportProcessor> processors = new ArrayList<>();
        if (lines != null) {
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                if (i == 0 && line != null) {
                    line = line.replace(BYTE_ORDER_MARK, "");
                }
                if (line == null || line.isBlank() || line.trim().startsWith(COMMENT_PREFIX) || isHeader(line)) {
                    continue;
                }
                processors.add(new ReportProcessor(line, i + 1, sourceName, incidentManager, priorityCalculator));
            }
        }

        List<Future<RescueIncident>> futures = new ArrayList<>();
        for (ReportProcessor processor : processors) {
            futures.add(executor.submit(processor));
        }

        List<RescueIncident> created = new ArrayList<>();
        List<String> failures = new ArrayList<>();
        for (int i = 0; i < futures.size(); i++) {
            String label = sourceName + " line " + processors.get(i).getLineNumber();
            try {
                created.add(waitFor(futures.get(i)));
            }
            catch (ExecutionException e) {
                failures.add(describe(e.getCause(), label));
            }
            catch (TimeoutException e) {
                futures.get(i).cancel(true);
                failures.add(label + ": timed out after " + TASK_TIMEOUT_SECONDS + " seconds");
            }
            catch (InterruptedException e) {
                throw interrupted(futures);
            }
        }
        return finish("Incoming reports", created, failures, start);
    }

    // ---- Calculate Priorities Concurrently ----
    // Recalculates the priority of every given incident in parallel.
    public BatchResult<RescueIncident> assessPriorities(Collection<RescueIncident> incidents)
            throws RescueSystemException {
        ensureRunning();
        long start = System.currentTimeMillis();
        System.out.println("Calculating priorities on " + threadCount + " threads...");

        List<PriorityTask> tasks = new ArrayList<>();
        List<Future<?>> futures = new ArrayList<>();
        if (incidents != null) {
            for (RescueIncident incident : incidents) {
                if (incident == null) {
                    continue;
                }
                PriorityTask task = new PriorityTask(incident, priorityCalculator);
                tasks.add(task);
                futures.add(executor.submit(task)); // Runnable: the Future only signals completion
            }
        }

        List<RescueIncident> assessed = new ArrayList<>();
        List<String> failures = new ArrayList<>();
        for (int i = 0; i < futures.size(); i++) {
            PriorityTask task = tasks.get(i);
            String label = task.getIncident().getIncidentId();
            try {
                waitFor(futures.get(i));
                // Future.get() guarantees the task's writes are visible here.
                if (task.isSuccessful()) {
                    assessed.add(task.getIncident());
                }
                else {
                    failures.add(task.getErrorMessage());
                }
            }
            catch (ExecutionException e) {
                failures.add(describe(e.getCause(), label)); // an unexpected RuntimeException
            }
            catch (TimeoutException e) {
                futures.get(i).cancel(true);
                failures.add(label + ": timed out after " + TASK_TIMEOUT_SECONDS + " seconds");
            }
            catch (InterruptedException e) {
                throw interrupted(futures);
            }
        }
        return finish("Priority calculation", assessed, failures, start);
    }

    // Convenience: recalculates every incident currently stored.
    public BatchResult<RescueIncident> assessAllPriorities() throws RescueSystemException {
        return assessPriorities(incidentManager.getAllIncidents());
    }

    // ---- Search Teams For Many Pending Incidents Concurrently ----
    // Searches for suitable teams for every given incident in parallel. Nothing is assigned: the coordinator picks from the results.
    public Map<RescueIncident, List<RescueTeam>> searchTeams(Collection<RescueIncident> incidents)
            throws RescueSystemException {
        ensureRunning();
        long start = System.currentTimeMillis();
        System.out.println("Searching teams on " + threadCount + " threads...");

        List<RescueTeam> teams = incidentManager.getAllTeams(); // one snapshot shared by every task
        List<TeamSearchTask> tasks = new ArrayList<>();
        List<Future<List<RescueTeam>>> futures = new ArrayList<>();
        if (incidents != null) {
            for (RescueIncident incident : incidents) {
                if (incident == null) {
                    continue;
                }
                TeamSearchTask task = new TeamSearchTask(incident, teams, teamMatcher);
                tasks.add(task);
                futures.add(executor.submit(task));
            }
        }

        // LinkedHashMap keeps the incidents in the order given.
        Map<RescueIncident, List<RescueTeam>> results = new LinkedHashMap<>();
        List<String> failures = new ArrayList<>();
        for (int i = 0; i < futures.size(); i++) {
            RescueIncident incident = tasks.get(i).getIncident();
            try {
                results.put(incident, waitFor(futures.get(i)));
            }
            catch (ExecutionException e) {
                failures.add(describe(e.getCause(), incident.getIncidentId()));
            }
            catch (TimeoutException e) {
                futures.get(i).cancel(true);
                failures.add(incident.getIncidentId() + ": timed out after " + TASK_TIMEOUT_SECONDS + " seconds");
            }
            catch (InterruptedException e) {
                throw interrupted(futures);
            }
        }
        finish("Team search", new ArrayList<>(results.keySet()), failures, start);
        return results;
    }

    // Convenience: searches for every incident that is still REPORTED or PENDING_ASSIGNMENT.
    public Map<RescueIncident, List<RescueTeam>> searchTeamsForPendingIncidents() throws RescueSystemException {
        return searchTeams(incidentManager.getPendingIncidents());
    }

    // ---- Shutdown ----
    // Stops accepting new tasks and waits for running ones to finish. If they don't finish in time, they are interrupted with shutdownNow().
    public void shutdown() {
        if (executor.isShutdown()) {
            return;
        }
        executor.shutdown();
        try {
            if (!executor.awaitTermination(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                executor.shutdownNow();
                executor.awaitTermination(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            }
        }
        catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt(); // keep the interrupt for whoever called shutdown()
        }
    }

    // Lets the runner be used in try-with-resources.
    @Override
    public void close() {
        shutdown();
    }

    public boolean isShutdown() {
        return executor.isShutdown();
    }

    public int getThreadCount() {
        return threadCount;
    }

    // ---- Helpers ----
    // Names threads EX: rescue-worker-1, rescue-worker-2 ... so console output shows which thread did what.
    private static ThreadFactory namedThreadFactory() {
        AtomicInteger number = new AtomicInteger(0);
        return task -> {
            Thread thread = new Thread(task, THREAD_NAME_PREFIX + number.incrementAndGet());
            thread.setDaemon(true); // a stuck worker can never keep the program from exiting
            return thread;
        };
    }

    private void ensureRunning() throws RescueSystemException {
        if (executor.isShutdown()) {
            throw new RescueSystemException("The concurrent task runner has been shut down.");
        }
    }

    private static <T> T waitFor(Future<T> future)
            throws ExecutionException, TimeoutException, InterruptedException {
        return future.get(TASK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    // Cancels whatever is still running and turns the interrupt into a RescueSystemException.
    private static RescueSystemException interrupted(List<? extends Future<?>> futures) {
        for (Future<?> future : futures) {
            future.cancel(true);
        }
        Thread.currentThread().interrupt();
        return new RescueSystemException("The batch was interrupted before all tasks finished.");
    }

    // RescueSystemException messages already say what went wrong; anything else is unexpected.
    private static String describe(Throwable cause, String label) {
        if (cause instanceof RescueSystemException) {
            return cause.getMessage();
        }
        return label + ": unexpected error " + cause;
    }

    private static boolean isHeader(String line) {
        return line.trim().toLowerCase().startsWith("animaltype");
    }

    private static <T> BatchResult<T> finish(String jobName, List<T> succeeded, List<String> failures, long start) {
        BatchResult<T> result = new BatchResult<>(succeeded, failures, System.currentTimeMillis() - start);
        System.out.println(jobName + " finished: " + result);
        return result;
    }

    // ---- Result Of One Batch ----
    // What a batch produced: the items that succeeded, an error message for each failure, and how long it took. Immutable, so it can be passed around freely.
    public static final class BatchResult<T> {
        private final List<T> succeeded;
        private final List<String> failures;
        private final long elapsedMillis;

        private BatchResult(List<T> succeeded, List<String> failures, long elapsedMillis) {
            this.succeeded = List.copyOf(succeeded);
            this.failures = List.copyOf(failures);
            this.elapsedMillis = elapsedMillis;
        }

        public List<T> getSucceeded() {
            return succeeded;
        }

        public List<String> getFailures() {
            return failures;
        }

        public int getSuccessCount() {
            return succeeded.size();
        }

        public int getFailureCount() {
            return failures.size();
        }

        public boolean hasFailures() {
            return !failures.isEmpty();
        }

        public long getElapsedMillis() {
            return elapsedMillis;
        }

        @Override
        public String toString() {
            return succeeded.size() + " succeeded, " + failures.size() + " failed in " + elapsedMillis + " ms";
        }
    }
}