package Model;

import Exceptions.RescueSystemException;
import Model.Animal.Animal;
import Model.Animal.AnimalFactory;
import Util.Constants;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;

public class RescueIncident implements Comparable<RescueIncident> {
    // Extra Skill Than Required.
    public static final String EXTRACTION_SKILL = "EXTRACTION";
    public static final String FIRST_AID_SKILL = "FIRST_AID";

    // Column Order
    public static final String CSV_HEADER = "incidentId,animalType,animalCount,specialCondition,condition,"
            + "location,immediateDanger,specialRequirements,reporterName,reporterContact,reporterEmail,"
            + "reporterIsStaff,priorityScore,priorityLevel,status,assignedTeamId,reportedAt";

    private static final String ID_PATTERN = "INC-\\d{4,}";   // matches IdGenerator output, e.g. INC-0001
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

    @Override
    public int compareTo(RescueIncident o) {
        return 0;
    }
}
