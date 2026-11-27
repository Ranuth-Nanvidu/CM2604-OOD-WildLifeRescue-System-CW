package IO;

import Exceptions.RescueSystemException;
import Model.*;
import Model.Animal.*;
import Util.Constants;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Converts between one CSV line and one model object, in both directions.
 *
 * This class does no file access: FileManager reads and writes the lines.
 * Keeping the two apart means each one can be tested on its own
 *
 * Field format
 *   - Fields are separated by commas. A field that contains a comma or a quote
 *     is wrapped in double quotes,
 *   - Lists inside one field are separated by ';',
 *   - Parts of one list item are separated by ':'.
 */
public class CsvParser {
    // ---- Headers (first line of each file) ----
    public static final String TEAM_HEADER =
            "teamId,members,animalCategories,skills,equipment,status,"
                    + "maxSimultaneous,currentWorkload,baseLocation";

    public static final String INCIDENT_HEADER =
            "incidentId,animalType,count,specialCondition,condition,location,immediateDanger,"
                    + "specialRequirements,reporterName,reporterContact,reporterEmail,reporterIsStaff,"
                    + "priorityScore,priorityLevel,status,assignedTeamId,reportedAt";

    // ---- Column counts ----
    private static final int TEAM_COLUMNS = 9;
    private static final int INCIDENT_COLUMNS = 17;

    // ---- Separators ----
    private static final char FIELD_SEPARATOR = ',';
    private static final char QUOTE = '"';
    private static final String LIST_SEPARATOR = ";";
    private static final String PART_SEPARATOR = ":";

    private static final int MEMBER_PARTS = 4;  // memberId:name:contactNumber:specialisation

    private static final DateTimeFormatter TIMESTAMP_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    // Utility class
    private CsvParser() {
    }

    // ---- Teams ----
    // Builds a RescueTeam from one line of teams.csv.
    public static RescueTeam parseTeam(String line) {
        List<String> fields = splitLine(line);
        if (fields.size() != TEAM_COLUMNS) {
            throw new IllegalArgumentException("expected " + TEAM_COLUMNS + " columns but found "
                    + fields.size());
        }

        String teamId = required(fields.get(0), "teamId").toUpperCase();
        Set<String> categories = parseUpperCaseSet(fields.get(2));
        Set<String> skills = parseUpperCaseSet(fields.get(3));
        String status = required(fields.get(5), "status").toUpperCase();
        int maxSimultaneous = parseInt(fields.get(6), "maxSimultaneous");

        // A blank workload means the team has no incidents yet; a blank base location is allowed.
        int currentWorkload = fields.get(7).isBlank() ? 0 : parseInt(fields.get(7), "currentWorkload");
        String baseLocation = blankToNull(fields.get(8));

        for (String category : categories) {
            if (!AnimalFactory.isValidType(category)) {
                throw new IllegalArgumentException("unknown animal category '" + category
                        + "'. Valid categories are " + AnimalFactory.VALID_TYPES);
            }
        }
        if (currentWorkload < 0 || currentWorkload > maxSimultaneous) {
            throw new IllegalArgumentException("currentWorkload must be between 0 and maxSimultaneous ("
                    + maxSimultaneous + ") but was " + currentWorkload);
        }

        try {
            List<TeamMember> members = parseMembers(fields.get(1));
            List<Equipment> equipment = parseEquipment(fields.get(4));
            return new RescueTeam(teamId, members, categories, skills, equipment,
                    maxSimultaneous, status, currentWorkload, baseLocation);
        }
        catch (RescueSystemException e) {
            // The model rejected a value. Keep its message and its exception as the cause.
            throw new IllegalArgumentException(e.getMessage(), e);
        }
    }

    // Turns a RescueTeam into one line for teams.csv (the reverse of parseTeam).
    public static String toCsvRow(RescueTeam team) {
        String members = team.getMembers().stream()
                .map(m -> String.join(PART_SEPARATOR,
                        m.getMemberId(), m.getName(), m.getContactNumber(), m.getSpecialisation()))
                .collect(Collectors.joining(LIST_SEPARATOR));

        return joinFields(
                team.getTeamId(),
                members,
                String.join(LIST_SEPARATOR, team.getAnimalCategories()),
                String.join(LIST_SEPARATOR, team.getSkills()),
                joinEquipment(team.getEquipment()),
                team.getStatus(),
                String.valueOf(team.getMaxSimultaneous()),
                String.valueOf(team.getCurrentWorkload()),
                nullToBlank(team.getBaseLocation())
        );
    }

    // ---- Incidents ----
    /**
     * Builds a RescueIncident from one line of incidents.csv.
     * Priority, status, assigned team and timestamp are restored if present,
     * so an incident comes back exactly as it was saved.
     */
    public static RescueIncident parseIncident(String line) {
        List<String> fields = splitLine(line);
        if (fields.size() != INCIDENT_COLUMNS) {
            throw new IllegalArgumentException("expected " + INCIDENT_COLUMNS + " columns but found "
                    + fields.size());
        }

        String incidentId = required(fields.get(0), "incidentId").toUpperCase();
        String animalType = fields.get(1);                    // AnimalFactory validates it
        int count = parseInt(fields.get(2), "count");
        boolean specialCondition = parseBoolean(fields.get(3), "specialCondition", false);
        String condition = required(fields.get(4), "condition").toUpperCase();
        String location = fields.get(5);                      // the incident rejects a blank location
        boolean immediateDanger = parseBoolean(fields.get(6), "immediateDanger", false);
        String reporterName = fields.get(8);
        String reporterContact = fields.get(9);
        String reporterEmail = blankToNull(fields.get(10));
        boolean reporterIsStaff = parseBoolean(fields.get(11), "reporterIsStaff", false);
        String scoreText = fields.get(12);
        String levelText = fields.get(13).toUpperCase();
        String status = fields.get(14).toUpperCase();
        String assignedTeamId = blankToNull(fields.get(15));
        String reportedAtText = fields.get(16);

        // Priority score and level are saved together, so they must be both present or both blank.
        if (scoreText.isBlank() != levelText.isBlank()) {
            throw new IllegalArgumentException(
                    "priorityScore and priorityLevel must both be given or both be blank");
        }
        Integer priorityScore = scoreText.isBlank() ? null : parseInt(scoreText, "priorityScore");
        // A blank time means "now", because RescueIncident needs a report time for sorting.
        LocalDateTime reportedAt = reportedAtText.isBlank() ? LocalDateTime.now() : parseTimestamp(reportedAtText);

        // A REPORTED / PENDING_ASSIGNMENT incident has no team yet. This must be checked here,
        // because setStatus() would quietly clear the team instead of reporting the bad row.
        boolean waitingForTeam = status.equals(Constants.REPORTED) || status.equals(Constants.PENDING_ASSIGNMENT);
        if (waitingForTeam && assignedTeamId != null) {
            throw new IllegalArgumentException("status " + status + " cannot have an assignedTeamId ("
                    + assignedTeamId + ")");
        }

        try {
            List<Equipment> requirements = parseEquipment(fields.get(7));
            Reporter reporter = new Reporter(reporterName, reporterContact, reporterEmail, reporterIsStaff);

            // reportedAt is final in RescueIncident, so it goes through the constructor.
            RescueIncident incident = new RescueIncident(incidentId, animalType, count, specialCondition,
                    condition, location, immediateDanger, requirements, reporter, reportedAt);

            if (priorityScore != null) {
                incident.setPriority(priorityScore, levelText);
            }
            // Order matters: setStatus() refuses ASSIGNED / IN_PROGRESS / COMPLETED until a team is set,
            // so the team is restored first. assignTeam() also sets the status to ASSIGNED.
            if (assignedTeamId != null) {
                incident.assignTeam(assignedTeamId);
            }
            if (!status.isBlank()) {
                incident.setStatus(status);
            }
            checkStatusMatchesTeam(incident);
            return incident;

        }
        catch (RescueSystemException e) {
            throw new IllegalArgumentException(e.getMessage(), e);
        }
    }

    // Turns a RescueIncident into one line for incidents.csv (the reverse of parseIncident).
    public static String toCsvRow(RescueIncident incident) {
        Animal animal = incident.getAnimal();
        Reporter reporter = incident.getReporter();
        boolean assessed = incident.getPriorityLevel() != null && !incident.getPriorityLevel().isBlank();

        return joinFields(
                incident.getIncidentId(),
                animal.getCategory(),
                String.valueOf(animal.getCount()),
                String.valueOf(hasSpecialCondition(animal)),
                incident.getCondition(),
                incident.getLocation(),
                String.valueOf(incident.isImmediateDanger()),
                joinEquipment(incident.getSpecialRequirements()),
                reporter.getName(),
                reporter.getContactNumber(),
                nullToBlank(reporter.getEmail()),
                String.valueOf(reporter.isStaff()),
                assessed ? String.valueOf(incident.getPriorityScore()) : "",
                assessed ? incident.getPriorityLevel() : "",
                nullToBlank(incident.getStatus()),
                nullToBlank(incident.getAssignedTeamId()),
                incident.getReportedAt() == null ? ""
                        : incident.getReportedAt().truncatedTo(ChronoUnit.SECONDS).format(TIMESTAMP_FORMAT)
        );
    }

    // ---- Low Level CSV Handling ----
    // Splits one CSV line into trimmed fields. Supports quoted fields,
    public static List<String> splitLine(String line) {
        if (line == null) {
            throw new IllegalArgumentException("line is null");
        }
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (inQuotes) {
                if (c == QUOTE) {
                    boolean escapedQuote = i + 1 < line.length() && line.charAt(i + 1) == QUOTE;
                    if (escapedQuote) {
                        current.append(QUOTE);
                        i++; // skip the second quote
                    }
                    else {
                        inQuotes = false; // closing quote
                    }
                }
                else {
                    current.append(c);
                }
            }
            else if (c == QUOTE) {
                inQuotes = true;
            }
            else if (c == FIELD_SEPARATOR) {
                fields.add(current.toString().trim());
                current.setLength(0);
            }
            else {
                current.append(c);
            }
        }
        if (inQuotes) {
            throw new IllegalArgumentException("a quoted field is not closed");
        }
        fields.add(current.toString().trim());
        return fields;
    }

    /**
     * Prepares one value for writing: wraps it in quotes if it contains a comma or a quote,
     * and replaces line breaks with spaces so every record stays on one line.
     */
    public static String escape(String value) {
        if (value == null) {
            return "";
        }
        String clean = value.replace('\r', ' ').replace('\n', ' ');
        if (clean.indexOf(FIELD_SEPARATOR) >= 0 || clean.indexOf(QUOTE) >= 0) {
            return QUOTE + clean.replace("\"", "\"\"") + QUOTE;
        }
        return clean;
    }

    // ---- Private Helpers ----
    private static String joinFields(String... values) {
        StringBuilder row = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                row.append(FIELD_SEPARATOR);
            }
            row.append(escape(values[i]));
        }
        return row.toString();
    }

    private static List<TeamMember> parseMembers(String field) throws RescueSystemException {
        List<TeamMember> members = new ArrayList<>();
        for (String item : splitList(field)) {
            String[] parts = item.split(PART_SEPARATOR, -1);
            if (parts.length != MEMBER_PARTS) {
                throw new IllegalArgumentException("member '" + item
                        + "' must be memberId:name:contactNumber:specialisation");
            }
            members.add(new TeamMember(parts[0].trim(), parts[1].trim(), parts[2].trim(), parts[3].trim()));
        }
        return members;
    }

    private static List<Equipment> parseEquipment(String field) throws RescueSystemException {
        List<Equipment> equipment = new ArrayList<>();
        for (String item : splitList(field)) {
            String[] parts = item.split(PART_SEPARATOR, 2);
            String name = parts[0].trim().toUpperCase();
            String description = parts.length > 1 ? parts[1].trim() : "";
            equipment.add(new Equipment(name, description));
        }
        return equipment;
    }

    private static String joinEquipment(Collection<Equipment> equipment) {
        return equipment.stream()
                .map(e -> e.getDescription() == null || e.getDescription().isBlank()
                        ? e.getName()
                        : e.getName() + PART_SEPARATOR + e.getDescription())
                .collect(Collectors.joining(LIST_SEPARATOR));
    }

    private static Set<String> parseUpperCaseSet(String field) {
        Set<String> values = new LinkedHashSet<>();
        for (String item : splitList(field)) {
            values.add(item.toUpperCase());
        }
        return values;
    }

    private static List<String> splitList(String field) {
        List<String> items = new ArrayList<>();
        if (field == null || field.isBlank()) {
            return items;
        }
        for (String item : field.split(LIST_SEPARATOR)) {
            if (!item.isBlank()) {
                items.add(item.trim());
            }
        }
        return items;
    }

    /**
     * Each animal subclass stores its own special condition under a different name.
     * This maps them back to the single true/false column that AnimalFactory.create(...) expects.
     */
    private static boolean hasSpecialCondition(Animal animal) {
        if (animal instanceof Bird) {
            return !((Bird) animal).isFlightCapable();        // true = grounded
        }
        if (animal instanceof Mammal) {
            return ((Mammal) animal).hasDependentYoung();
        }
        if (animal instanceof Reptile) {
            return ((Reptile) animal).isVenomous();
        }
        if (animal instanceof Amphibian) {
            return ((Amphibian) animal).isAtDehydrationRisk();
        }
        return false;
    }

    // ASSIGNED and IN_PROGRESS incidents must say which team has them.
    private static void checkStatusMatchesTeam(RescueIncident incident) {
        String status = incident.getStatus();
        boolean needsTeam = Constants.ASSIGNED.equals(status) || Constants.IN_PROGRESS.equals(status);
        if (needsTeam && incident.getAssignedTeamId() == null) {
            throw new IllegalArgumentException("status " + status + " requires an assignedTeamId");
        }
    }

    private static String required(String value, String column) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(column + " is required");
        }
        return value.trim();
    }

    private static int parseInt(String value, String column) {
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(column + " must be a whole number but was '" + value + "'", e);
        }
    }

    /**
     * Stricter than Boolean.parseBoolean, which silently turns any typo into false.
     * Accepts true/false, yes/no, y/n and 1/0 (any case). Blank gives the default.
     */
    private static boolean parseBoolean(String value, String column, boolean defaultValue) {
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        switch (value.trim().toUpperCase()) {
            case "TRUE": case "YES": case "Y": case "1":
                return true;
            case "FALSE": case "NO": case "N": case "0":
                return false;
            default:
                throw new IllegalArgumentException(column + " must be true or false but was '" + value + "'");
        }
    }

    private static LocalDateTime parseTimestamp(String value) {
        try {
            return LocalDateTime.parse(value.trim(), TIMESTAMP_FORMAT);
        } catch (DateTimeParseException e) {
            // DateTimeParseException is not an IllegalArgumentException, so convert it.
            throw new IllegalArgumentException("reportedAt must look like 2026-11-25T14:30:00 but was '"
                    + value + "'", e);
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String nullToBlank(String value) {
        return value == null ? "" : value;
    }
}