package Util;

import java.util.List;

// Validated string constants.
public final class Constants {

    private Constants() {
    }

    // ---- Incident status ----
    public static final String REPORTED = "REPORTED";
    public static final String PENDING_ASSIGNMENT = "PENDING_ASSIGNMENT";
    public static final String ASSIGNED = "ASSIGNED";
    public static final String IN_PROGRESS = "IN_PROGRESS";
    public static final String COMPLETED = "COMPLETED";

    // ---- Team status ----
    public static final String AVAILABLE = "AVAILABLE";
    public static final String TEAM_ASSIGNED = "ASSIGNED";
    public static final String UNAVAILABLE = "UNAVAILABLE";

    // ---- Priority levels ----
    public static final String CRITICAL = "CRITICAL";
    public static final String HIGH = "HIGH";
    public static final String MEDIUM = "MEDIUM";
    public static final String LOW = "LOW";

    // ---- Conditions ----
    public static final String INJURED = "INJURED";
    public static final String TRAPPED = "TRAPPED";
    public static final String DISPLACED = "DISPLACED";
    public static final String ABANDONED = "ABANDONED";

    // ---- Valid values (List.of is immutable) ----
    public static final List<String> VALID_CONDITIONS = List.of(INJURED, TRAPPED, DISPLACED, ABANDONED);
    public static final List<String> VALID_PRIORITIES = List.of(CRITICAL, HIGH, MEDIUM, LOW);
    public static final List<String> VALID_INCIDENT_STATUSES = List.of(REPORTED, PENDING_ASSIGNMENT, ASSIGNED, IN_PROGRESS, COMPLETED);
    public static final List<String> VALID_TEAM_STATUSES = List.of(AVAILABLE, TEAM_ASSIGNED, UNAVAILABLE);
}