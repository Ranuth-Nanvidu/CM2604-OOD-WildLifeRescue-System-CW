package Exceptions;

// Thrown when an incident ID already exists.
public class DuplicateIncidentException extends RescueSystemException {
    private static final long serialVersionUID = 1L;

    private final String incidentId;

    public DuplicateIncidentException(String incidentId) {
        super("Duplicate incident ID: " + incidentId + " already exists.");
        this.incidentId = incidentId;
    }

    public String getIncidentId() {
        return incidentId;
    }
}
