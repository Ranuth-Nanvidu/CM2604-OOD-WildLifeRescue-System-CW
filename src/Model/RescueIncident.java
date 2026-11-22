package Model;

import Exceptions.InvalidPriorityException;
import Exceptions.InvalidTeamException;
import Exceptions.MissingLocationException;
import Exceptions.RescueSystemException;
import Model.Animal.Animal;
import Model.Animal.AnimalFactory;
import Util.Constants;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public class RescueIncident implements Comparable<RescueIncident> {
    // Extra Skill Than Required.
    public static final String EXTRACTION_SKILL = "EXTRACTION";
    public static final String FIRST_AID_SKILL = "FIRST_AID";

    // Column Order
    public static final String CSV_HEADER = "incidentId,animalType,animalCount,specialCondition,condition,"
            + "location,immediateDanger,specialRequirements,reporterName,reporterContact,reporterEmail,"
            + "reporterIsStaff,priorityScore,priorityLevel,status,assignedTeamId,reportedAt";

    private static final String ID_PATTERN = "INC-\\d{4,}";   // matches IdGenerator output, EX: INC-0001
    private static final int NOT_ASSESSED = -1;

    // ---- Set once in the constructor ----
    private final String incidentId;
    private final Animal animal;
    private final boolean animalSpecialCondition;
    private final String condition;
    private final String location;
    private final boolean immediateDanger;
    private final List<Equipment> specialRequirements;
    private final Reporter reporter;
    private final LocalDateTime reportedAt;

    // ---- Changes during the incident's life (guarded by synchronized) ----
    private int priorityScore = NOT_ASSESSED;
    private String priorityLevel;
    private String status = Constants.REPORTED;
    private String assignedTeamId;

    // Constructor For New Reports
    public RescueIncident(String incidentId, String animalType, int animalCount,
                          boolean animalSpecialCondition, String condition, String location,
                          boolean immediateDanger, Collection<Equipment> specialRequirements,
                          Reporter reporter) throws RescueSystemException {
        this(incidentId, animalType, animalCount, animalSpecialCondition, condition, location, immediateDanger, specialRequirements, reporter, LocalDateTime.now());
    }

    // Full Constructor
    public RescueIncident(String incidentId, String animalType, int animalCount,
                          boolean animalSpecialCondition, String condition, String location,
                          boolean immediateDanger, Collection<Equipment> specialRequirements,
                          Reporter reporter, LocalDateTime reportedAt) throws RescueSystemException {
        this.incidentId = validateIncidentId(incidentId);
        this.animal = AnimalFactory.create(animalType, animalCount, animalSpecialCondition);
        this.animalSpecialCondition = animalSpecialCondition;
        this.condition = validateCondition(condition);
        this.location = validateLocation(location);
        this.immediateDanger = immediateDanger;
        // LinkedHashSet removes duplicates and keeps order; List.copyOf makes it immutable.
        this.specialRequirements = specialRequirements == null ? List.of() : List.copyOf(new LinkedHashSet<>(specialRequirements));

        if (reporter == null) {
            throw new RescueSystemException("Reporter contact details are required for " + this.incidentId + ".");
        }
        this.reporter = reporter;

        if (reportedAt == null) {
            throw new RescueSystemException("Report time is missing for " + this.incidentId + ".");
        }
        this.reportedAt = reportedAt;
    }

    // ---- Getters For Final Fields ----
    public String getIncidentId() {
        return incidentId;
    }

    public Animal getAnimal() {
        return animal;
    }

    public boolean hasAnimalSpecialCondition() {
        return animalSpecialCondition;
    }

    public String getCondition() {
        return condition;
    }

    public String getLocation() {
        return location;
    }

    public boolean isImmediateDanger() {
        return immediateDanger;
    }

    public List<Equipment> getSpecialRequirements() {
        return specialRequirements;
    }

    public Reporter getReporter() {
        return reporter;
    }

    public LocalDateTime getReportedAt() {
        return reportedAt;
    }

    // ---- Skills A Team Needs ----
    public List<String> getRequiredSkills() {
        Set<String> required = new LinkedHashSet<>(animal.getRequiredSkills());
        switch (condition) {
            case Constants.TRAPPED:
                required.add(EXTRACTION_SKILL);
                break;
            case Constants.INJURED:
                required.add(FIRST_AID_SKILL);
                break;
            default:
                break; // DISPLACED and ABANDONED need no extra skill
        }
        return List.copyOf(required);
    }

    // ---- Priority ----
    // Stores the result of the priority calculation.
    public synchronized void setPriority(int score, String level) throws InvalidPriorityException {
        if(score < 0) {
            throw new InvalidPriorityException("Priority score cannot be negative (got " + score
                    + ") for " + incidentId + ".");
        }
        String cleaned = "";
        if(level != null) {
            cleaned = level.trim().toUpperCase();
        }
        if(!Constants.VALID_PRIORITIES.contains(cleaned)) {
            throw new InvalidPriorityException("Invalid priority level '" + level + "' for " + incidentId
                    + ". Valid levels: " + String.join(", ", Constants.VALID_PRIORITIES) + ".");
        }
        this.priorityScore = score;
        this.priorityLevel = cleaned;
    }

    public synchronized int getPriorityScore() {
        return priorityScore;
    }

    public synchronized String getPriorityLevel() {
        return priorityLevel;
    }

    public synchronized boolean isPriorityAssessed() {
        return priorityLevel != null;
    }

    // ---- Assignment And Status ----
    // Records the assigned team and sets the status to ASSIGNED.
    public synchronized void assignTeam(String teamId) throws RescueSystemException {
        if (status.equals(Constants.COMPLETED)) {
            throw new RescueSystemException("Incident " + incidentId + " is already completed.");
        }
        if (teamId == null || teamId.isBlank()) {
            throw new InvalidTeamException("Team ID cannot be blank when assigning " + incidentId + ".");
        }
        this.assignedTeamId = teamId.trim().toUpperCase();
        this.status = Constants.ASSIGNED;
    }

    // Validated status change.
    public synchronized void setStatus(String newStatus) throws RescueSystemException {
        String cleaned = newStatus == null ? "" : newStatus.trim().toUpperCase();
        if (!Constants.VALID_INCIDENT_STATUSES.contains(cleaned)) {
            throw new RescueSystemException("Invalid incident status '" + newStatus + "'. Valid statuses: "
                    + String.join(", ", Constants.VALID_INCIDENT_STATUSES) + ".");
        }
        if (status.equals(Constants.COMPLETED) && !cleaned.equals(Constants.COMPLETED)) {
            throw new RescueSystemException("Incident " + incidentId + " is completed and cannot be reopened.");
        }
        boolean needsTeam = cleaned.equals(Constants.ASSIGNED)
                || cleaned.equals(Constants.IN_PROGRESS)
                || cleaned.equals(Constants.COMPLETED);
        if (needsTeam && assignedTeamId == null) {
            throw new RescueSystemException("Incident " + incidentId + " cannot be " + cleaned
                    + " without an assigned team.");
        }
        if (cleaned.equals(Constants.REPORTED) || cleaned.equals(Constants.PENDING_ASSIGNMENT)) {
            assignedTeamId = null;
        }
        this.status = cleaned;
    }

    public synchronized String getStatus() {
        return status;
    }

    public synchronized String getAssignedTeamId() {
        return assignedTeamId;
    }

    public synchronized boolean isPending() {
        return status.equals(Constants.REPORTED) || status.equals(Constants.PENDING_ASSIGNMENT);
    }

    public synchronized boolean isCompleted() {
        return status.equals(Constants.COMPLETED);
    }

    // ---- Sorting, Equality, Output ----
    // Natural order: higher priority score first, then earlier report, then incident ID.
    @Override
    public int compareTo(RescueIncident other) {
        int byScore = Integer.compare(other.getPriorityScore(), this.getPriorityScore());
        if (byScore != 0) {
            return byScore;
        }
        int byTime = this.reportedAt.compareTo(other.reportedAt);
        if (byTime != 0) {
            return byTime;
        }
        return this.incidentId.compareTo(other.incidentId);
    }

    // Two incidents are the same if they have the same ID (used for duplicate checks).
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        return incidentId.equals(((RescueIncident) o).incidentId);
    }

    @Override
    public int hashCode() {
        return incidentId.hashCode();
    }

    // One line of incidents.csv
    public synchronized String toCsvRow() {
        String equipmentNames = specialRequirements.stream()
                .map(Equipment::getName)
                .collect(Collectors.joining(";"));

        return String.join(",",
                incidentId,
                animal.getCategory(),
                String.valueOf(animal.getCount()),
                String.valueOf(animalSpecialCondition),
                condition,
                csvText(location),
                String.valueOf(immediateDanger),
                equipmentNames,
                reporter.getName(),
                reporter.getContactNumber(),
                reporter.getEmail(),
                String.valueOf(reporter.isStaff()),
                priorityScore == NOT_ASSESSED ? "" : String.valueOf(priorityScore),
                priorityLevel == null ? "" : priorityLevel,
                status,
                assignedTeamId == null ? "" : assignedTeamId,
                reportedAt.toString());
    }

    @Override
    public synchronized String toString() {
        String priority = priorityLevel == null ? "NOT ASSESSED" : priorityLevel + " " + priorityScore;
        String team = assignedTeamId == null ? "" : " (team " + assignedTeamId + ")";
        return incidentId + " [" + priority + "] " + animal + ", " + condition
                + (immediateDanger ? ", IMMEDIATE DANGER" : "")
                + " at " + location + " - " + status + team;
    }

    // ---- Validation Helpers ----
    private static String validateIncidentId(String incidentId) throws RescueSystemException {
        if (incidentId == null || incidentId.isBlank()) {
            throw new RescueSystemException("Incident ID cannot be blank.");
        }
        String cleaned = incidentId.trim().toUpperCase();
        if (!cleaned.matches(ID_PATTERN)) {
            throw new RescueSystemException("Invalid incident ID: '" + incidentId.trim()
                    + "'. Expected a format like INC-0001.");
        }
        return cleaned;
    }

    private static String validateCondition(String condition) throws InvalidPriorityException {
        String cleaned = condition == null ? "" : condition.trim().toUpperCase();
        if (!Constants.VALID_CONDITIONS.contains(cleaned)) {
            throw new InvalidPriorityException("Invalid condition '" + condition + "'. Valid conditions: "
                    + String.join(", ", Constants.VALID_CONDITIONS) + ".");
        }
        return cleaned;
    }

    private static String validateLocation(String location) throws MissingLocationException {
        if (location == null || location.isBlank()) {
            throw new MissingLocationException();
        }
        return location.trim().replaceAll("\\s+", " "); // also removes line breaks
    }

    private static String csvText(String value) {
        if (value.contains(",") || value.contains("\"")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
