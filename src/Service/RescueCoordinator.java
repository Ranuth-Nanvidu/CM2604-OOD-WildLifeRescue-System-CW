package Service;

import Exceptions.RescueSystemException;
import Model.Equipment;
import Model.Reporter;
import Model.RescueIncident;
import Model.RescueTeam;
import Util.Constants;
import IO.FileManager;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Runs the rescue workflow: report -> assess priority -> suggest teams -> assign -> update status.
 * ConsoleMenu calls this class for every action; it never talks to the user itself.
 */
public class RescueCoordinator {
    // Every incident status, in workflow order (used to validate input and in error messages).
    private static final List<String> VALID_STATUSES = List.of(Constants.REPORTED,
            Constants.PENDING_ASSIGNMENT, Constants.ASSIGNED, Constants.IN_PROGRESS, Constants.COMPLETED);

    // Status changes allowed through updateStatus().
    private static final Map<String, Set<String>> ALLOWED_TRANSITIONS = Map.of(
            Constants.REPORTED, Set.of(Constants.PENDING_ASSIGNMENT),
            Constants.PENDING_ASSIGNMENT, Set.of(),
            Constants.ASSIGNED, Set.of(Constants.IN_PROGRESS, Constants.COMPLETED,
                    Constants.PENDING_ASSIGNMENT), // PENDING_ASSIGNMENT = team withdrew
            Constants.IN_PROGRESS, Set.of(Constants.COMPLETED),
            Constants.COMPLETED, Set.of());

    private final IncidentManager incidentManager;
    private final TeamMatcher teamMatcher;
    private final PriorityCalculator priorityCalculator;
    private final FileManager fileManager;

    public RescueCoordinator(IncidentManager incidentManager, TeamMatcher teamMatcher,
                             PriorityCalculator priorityCalculator, FileManager fileManager) {
        if (incidentManager == null || teamMatcher == null
                || priorityCalculator == null || fileManager == null) {
            throw new IllegalArgumentException("RescueCoordinator needs all four collaborators.");
        }
        this.incidentManager = incidentManager;
        this.teamMatcher = teamMatcher;
        this.priorityCalculator = priorityCalculator;
        this.fileManager = fileManager;
    }

    // ---- Report Incident + Assess Incident Priority ----
    /**
     * Creates the incident, scores it, stores it and saves incidents.csv.
     * If saving fails, the incident is still kept in memory and is saved again on exit.
     */
    public RescueIncident reportIncident(String animalType, int animalCount, boolean specialCondition,
                                         String condition, String location, boolean immediateDanger,
                                         List<Equipment> specialRequirements, Reporter reporter)
            throws RescueSystemException, IOException {

        RescueIncident incident = createIncident(animalType, animalCount, specialCondition,
                condition, location, immediateDanger, specialRequirements, reporter);
        fileManager.saveIncidents(incidentManager.getAllIncidents());
        return incident;
    }

    /**
     * Same as reportIncident() but without saving. Used by the concurrent batch processor
     * (ReportProcessor threads), which saves once at the end instead of once per report.
     */
    public RescueIncident createIncident(String animalType, int animalCount, boolean specialCondition,
                                         String condition, String location, boolean immediateDanger,
                                         List<Equipment> specialRequirements, Reporter reporter)
            throws RescueSystemException {

        String incidentId = incidentManager.generateIncidentId();

        // The constructor validates everything and creates the Animal itself.
        RescueIncident incident = new RescueIncident(incidentId, animalType, animalCount,
                specialCondition, condition, location, immediateDanger, specialRequirements, reporter);

        priorityCalculator.assess(incident);
        incidentManager.addIncident(incident);
        return incident;
    }

    // Recalculates the priority of an existing incident
    public RescueIncident assessPriority(String incidentId) throws RescueSystemException {
        RescueIncident incident = incidentManager.getIncident(incidentId);
        synchronized (incident) {
            priorityCalculator.assess(incident);
        }
        return incident;
    }

    public String explainPriority(String incidentId) throws RescueSystemException {
        return priorityCalculator.explainScore(incidentManager.getIncident(incidentId));
    }

    // ---- Search Available Teams ----
    public List<RescueTeam> suggestTeams(String incidentId) throws RescueSystemException {
        RescueIncident incident = incidentManager.getIncident(incidentId);
        List<RescueTeam> suitable = teamMatcher.findSuitableTeams(incident, incidentManager.getAllTeams());

        if (suitable.isEmpty()) {
            synchronized (incident) {
                if (Constants.REPORTED.equals(incident.getStatus())) {
                    incident.setStatus(Constants.PENDING_ASSIGNMENT);
                }
            }
        }
        return suitable;
    }

    /**
     * Explains, team by team, why each one can't take the incident.
     * Shown by the console when suggestTeams() returns an empty list.
     */
    public String explainNoMatch(String incidentId) throws RescueSystemException {
        RescueIncident incident = incidentManager.getIncident(incidentId);
        StringBuilder text = new StringBuilder("No suitable team for " + incident.getIncidentId() + ":");

        for (RescueTeam team : incidentManager.getAllTeams()) {
            List<String> reasons = teamMatcher.getUnsuitableReasons(incident, team);
            if (!reasons.isEmpty()) {
                text.append(System.lineSeparator())
                        .append("  ").append(team.getTeamId()).append(": ").append(String.join("; ", reasons));
            }
        }
        return text.toString();
    }
}