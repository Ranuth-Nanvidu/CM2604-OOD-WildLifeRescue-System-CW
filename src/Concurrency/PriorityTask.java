package Concurrency;

import Exceptions.InvalidPriorityException;
import Model.RescueIncident;
import Service.PriorityCalculator;

/**
 * Calculates and stores the priority of one incident.
 * Used after loading incidents.csv, so every incident's priority is recalculated in parallel.
 *
 * Runnable, because nothing needs to be returned: the result is written onto the incident.
 * run() cannot throw a checked exception, so a failure is kept in this object instead
 * and read by ConcurrentTaskRunner once the task has finished.
 */
public class PriorityTask implements Runnable {
    private final RescueIncident incident;
    private final PriorityCalculator priorityCalculator;

    // Written by the worker thread, read by the main thread after Future.get().
    // volatile makes the write visible to the other thread.
    private volatile String errorMessage;
    private volatile boolean finished;

    public PriorityTask(RescueIncident incident, PriorityCalculator priorityCalculator) {
        if (incident == null || priorityCalculator == null) {
            throw new IllegalArgumentException("An incident and a PriorityCalculator are required");
        }
        this.incident = incident;
        this.priorityCalculator = priorityCalculator;
    }

    @Override
    public void run() {
        String thread = Thread.currentThread().getName();
        try {
            priorityCalculator.assess(incident);
            System.out.println("[" + thread + "] " + incident.getIncidentId() + " -> "
                    + incident.getPriorityLevel() + " (" + incident.getPriorityScore() + ")");
        }
        catch (InvalidPriorityException e) {
            errorMessage = incident.getIncidentId() + ": " + e.getMessage();
            System.out.println("[" + thread + "] " + incident.getIncidentId() + " FAILED: " + e.getMessage());
        }
        finally {
            finished = true;
        }
    }

    public RescueIncident getIncident() {
        return incident;
    }

    public boolean isFinished() {
        return finished;
    }

    // True only when the task ran and the priority was stored.
    public boolean isSuccessful() {
        return finished && errorMessage == null;
    }

    // Null if the task succeeded or has not run yet.
    public String getErrorMessage() {
        return errorMessage;
    }
}