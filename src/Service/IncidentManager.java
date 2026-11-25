package Service;

import Exceptions.DuplicateIncidentException;
import Exceptions.InvalidTeamException;
import Exceptions.RescueSystemException;
import Model.RescueIncident;
import Model.RescueTeam;
import Util.Constants;
import Util.IdGenerator;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

// Stores every incident and team in memory.

public class IncidentManager {
    public static final String INCIDENT_ID_PREFIX = "INC";

    // Statuses that mean the incident is still waiting for a team.
    private static final Set<String> PENDING_STATUSES =
            Set.of(Constants.REPORTED, Constants.PENDING_ASSIGNMENT);

    // Statuses that mean a team is working on the incident.
    private static final Set<String> ACTIVE_STATUSES =
            Set.of(Constants.ASSIGNED, Constants.IN_PROGRESS);

    private final ConcurrentHashMap<String, RescueIncident> incidents = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, RescueTeam> teams = new ConcurrentHashMap<>();
    private final IdGenerator idGenerator = new IdGenerator(INCIDENT_ID_PREFIX);

    // ---- Incidents ----
    public String generateIncidentId() {
        return idGenerator.nextId();
    }

    public void addIncident(RescueIncident incident) throws DuplicateIncidentException {
        String key = normaliseId(incident.getIncidentId());
        if (incidents.putIfAbsent(key, incident) != null) {
            throw new DuplicateIncidentException(incident.getIncidentId());
        }
        idGenerator.registerExisting(key); // keeps generated IDs ahead of IDs loaded from CSV
    }

    public RescueIncident getIncident(String incidentId) throws RescueSystemException {
        RescueIncident incident = incidents.get(normaliseId(incidentId));
        if (incident == null) {
            throw new RescueSystemException("No incident found with ID '" + incidentId + "'.");
        }
        return incident;
    }

    public boolean containsIncident(String incidentId) {
        return incidents.containsKey(normaliseId(incidentId));
    }

    public List<RescueIncident> getAllIncidents() {
        return incidents.values().stream()
                .sorted()                       // uses RescueIncident.compareTo()
                .collect(Collectors.toUnmodifiableList());
    }

    public List<RescueIncident> getPendingIncidents() {
        return filterByStatuses(PENDING_STATUSES);
    }

    public List<RescueIncident> getActiveIncidents() {
        return filterByStatuses(ACTIVE_STATUSES);
    }

    public List<RescueIncident> getCompletedIncidents() {
        return filterByStatuses(Set.of(Constants.COMPLETED));
    }

    public List<RescueIncident> getIncidentsByStatus(String status) {
        return status == null ? List.of() : filterByStatuses(Set.of(status.trim().toUpperCase()));
    }

    public List<RescueIncident> getIncidentsByPriority(String priorityLevel) {
        if (priorityLevel == null) {
            return List.of();
        }
        String level = priorityLevel.trim().toUpperCase();
        return incidents.values().stream()
                .filter(incident -> level.equals(incident.getPriorityLevel()))
                .sorted()
                .collect(Collectors.toUnmodifiableList());
    }

    public List<RescueIncident> getIncidentsForTeam(String teamId) {
        String key = normaliseId(teamId);
        if (key.isEmpty()) {
            return List.of(); // otherwise it would match every unassigned incident
        }
        return incidents.values().stream()
                .filter(incident -> key.equals(normaliseId(incident.getAssignedTeamId())))
                .sorted()
                .collect(Collectors.toUnmodifiableList());
    }

    public int getIncidentCount() {
        return incidents.size();
    }

    // ---- Teams ----
    public void addTeam(RescueTeam team) throws InvalidTeamException {
        if (team == null) {
            throw new InvalidTeamException("Team details are missing.");
        }
        if (teams.putIfAbsent(normaliseId(team.getTeamId()), team) != null) {
            throw new InvalidTeamException("A team with ID '" + team.getTeamId() + "' is already registered.");
        }
    }

    public RescueTeam getTeam(String teamId) throws InvalidTeamException {
        RescueTeam team = teams.get(normaliseId(teamId));
        if (team == null) {
            throw new InvalidTeamException("No rescue team found with ID '" + teamId + "'.");
        }
        return team;
    }

    public boolean containsTeam(String teamId) {
        return teams.containsKey(normaliseId(teamId));
    }

    public List<RescueTeam> getAllTeams() {
        return teams.values().stream()
                .sorted(Comparator.comparing(RescueTeam::getTeamId))
                .collect(Collectors.toUnmodifiableList());
    }

    public List<RescueTeam> getAvailableTeams() {
        return teams.values().stream()
                .filter(team -> Constants.AVAILABLE.equals(team.getStatus()))
                .sorted(Comparator.comparing(RescueTeam::getTeamId))
                .collect(Collectors.toUnmodifiableList());
    }

    public int getTeamCount() {
        return teams.size();
    }

    // ---- Helpers ----
    private List<RescueIncident> filterByStatuses(Collection<String> statuses) {
        return incidents.values().stream()
                .filter(incident -> statuses.contains(incident.getStatus()))
                .sorted()
                .collect(Collectors.toUnmodifiableList());
    }

    // IDs are matched without case or extra spaces.
    private static String normaliseId(String id) {
        if (id == null) {
            return "";
        }
        return id.trim().toUpperCase();
    }
}