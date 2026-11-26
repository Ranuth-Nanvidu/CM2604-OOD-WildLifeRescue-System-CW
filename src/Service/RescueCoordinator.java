package Service;

import Exceptions.InvalidTeamException;
import Exceptions.MissingEquipmentException;
import Exceptions.RescueSystemException;
import Exceptions.TeamUnavailableException;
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

    // ---- Assign Rescue Team ----
    // Assigns a team chosen by the coordinator, then saves incidents and teams.
    public void assignTeam(String incidentId, String teamId) throws RescueSystemException, IOException {
        RescueIncident incident = incidentManager.getIncident(incidentId);
        RescueTeam team = incidentManager.getTeam(teamId);

        synchronized (incident) {
            String status = incident.getStatus();
            if (!Constants.REPORTED.equals(status) && !Constants.PENDING_ASSIGNMENT.equals(status)) {
                throw new RescueSystemException("Incident " + incident.getIncidentId()
                        + " cannot be assigned because its status is " + status + ".");
            }

            // Availability and workload
            if (!Constants.AVAILABLE.equals(team.getStatus())) {
                throw new TeamUnavailableException(team.getTeamId(), team.getStatus());
            }
            if (team.getCurrentWorkload() >= team.getMaxSimultaneous()) {
                throw new TeamUnavailableException(team.getTeamId(), "at maximum workload ("
                        + team.getCurrentWorkload() + "/" + team.getMaxSimultaneous() + ")");
            }

            // Animal type and skills
            String category = incident.getAnimal().getCategory();
            if (!team.canHandle(category)) {
                throw new InvalidTeamException("Team " + team.getTeamId() + " does not handle " + category + ".");
            }
            List<String> missingSkills = teamMatcher.findMissingSkills(incident, team);
            if (!missingSkills.isEmpty()) {
                throw new InvalidTeamException("Team " + team.getTeamId()
                        + " is missing required skills: " + String.join(", ", missingSkills));
            }

            // Equipment
            List<String> missingEquipment = teamMatcher.findMissingEquipment(incident, team);
            if (!missingEquipment.isEmpty()) {
                throw new MissingEquipmentException(team.getTeamId(), missingEquipment);
            }

            // takeIncident() is synchronized and re-checks the limit, so if another thread
            // took the team's last slot after the checks above, this throws instead of over-assigning.
            team.takeIncident();
            incident.assignTeam(team.getTeamId()); // records the team and sets status to ASSIGNED
        }
        saveAll();
    }

    // Assigns the best suitable team automatically.
    public RescueTeam autoAssign(String incidentId) throws RescueSystemException, IOException {
        List<RescueTeam> suitable = suggestTeams(incidentId);
        if (suitable.isEmpty()) {
            return null;
        }
        RescueTeam best = suitable.get(0);
        assignTeam(incidentId, best.getTeamId());
        return best;
    }

    // ---- Update Incident Status ----
    // Moves an incident to a new status. COMPLETED, or PENDING_ASSIGNMENT after the team withdraws, frees up the team's slot.
    public void updateStatus(String incidentId, String newStatus) throws RescueSystemException, IOException {
        if (newStatus == null || newStatus.isBlank()) {
            throw new RescueSystemException("New status is required.");
        }
        String target = newStatus.trim().toUpperCase();
        if (!VALID_STATUSES.contains(target)) {
            throw new RescueSystemException("Unknown incident status '" + newStatus
                    + "'. Valid statuses are " + VALID_STATUSES + ".");
        }

        RescueIncident incident = incidentManager.getIncident(incidentId);
        synchronized (incident) {
            String current = incident.getStatus();
            Set<String> allowed = ALLOWED_TRANSITIONS.getOrDefault(current, Set.of());

            if (!allowed.contains(target)) {
                String hint = Constants.ASSIGNED.equals(target) ? " Use 'Find & assign team' instead." : "";
                throw new RescueSystemException("Cannot change incident " + incident.getIncidentId()
                        + " from " + current + " to " + target + "." + hint);
            }

            boolean teamIsFreed = Constants.COMPLETED.equals(target)
                    || (Constants.ASSIGNED.equals(current) && Constants.PENDING_ASSIGNMENT.equals(target));

            if (teamIsFreed && incident.getAssignedTeamId() != null) {
                RescueTeam team = incidentManager.getTeam(incident.getAssignedTeamId());
                team.releaseIncident();
            }
            // setStatus(PENDING_ASSIGNMENT) clears the assigned team (team withdrew);
            // a completed incident keeps its team for the report.
            incident.setStatus(target);
        }
        saveAll();
    }

    // ---- Register Rescue Team ----
    public void registerTeam(RescueTeam team) throws RescueSystemException, IOException {
        incidentManager.addTeam(team);
        fileManager.saveTeams(incidentManager.getAllTeams());
    }

    // Lets a team mark itself AVAILABLE or UNAVAILABLE.
    public void updateTeamStatus(String teamId, String newStatus) throws RescueSystemException, IOException {
        RescueTeam team = incidentManager.getTeam(teamId);
        team.setStatus(newStatus);
        fileManager.saveTeams(incidentManager.getAllTeams());
    }

    // ---- View Incident, Generate Rescue Report ----
    public RescueIncident getIncident(String incidentId) throws RescueSystemException {
        return incidentManager.getIncident(incidentId);
    }

    public List<RescueIncident> getAllIncidents() {
        return incidentManager.getAllIncidents();
    }

    public List<RescueIncident> getPendingIncidents() {
        return incidentManager.getPendingIncidents();
    }

    public List<RescueTeam> getAllTeams() {
        return incidentManager.getAllTeams();
    }

    public String generateReport() throws IOException {
        return fileManager.generateReport(incidentManager.getAllIncidents()).toString();
    }

    // Saves incidents and teams. Called after every change and on exit.
    public void saveAll() throws IOException {
        fileManager.saveIncidents(incidentManager.getAllIncidents());
        fileManager.saveTeams(incidentManager.getAllTeams());
    }

    public IncidentManager getIncidentManager() {
        return incidentManager;
    }

    public TeamMatcher getTeamMatcher() {
        return teamMatcher;
    }

    public PriorityCalculator getPriorityCalculator() {
        return priorityCalculator;
    }
}