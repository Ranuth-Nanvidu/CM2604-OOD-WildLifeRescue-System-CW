package IO;

import Exceptions.RescueSystemException;
import Model.*;
import Model.Animal.Animal;
import Model.Animal.AnimalFactory;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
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
    private static final int TEAM_COLUMNS_SHORT = 7;   // older format without workload and base location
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
        if (fields.size() != TEAM_COLUMNS && fields.size() != TEAM_COLUMNS_SHORT) {
            throw new IllegalArgumentException("expected " + TEAM_COLUMNS + " columns but found "
                    + fields.size());
        }

        String teamId = required(fields.get(0), "teamId").toUpperCase();
        Set<String> categories = parseUpperCaseSet(fields.get(2));
        Set<String> skills = parseUpperCaseSet(fields.get(3));
        String status = required(fields.get(5), "status").toUpperCase();
        int maxSimultaneous = parseInt(fields.get(6), "maxSimultaneous");

        // The last two columns are optional, so files in the shorter format still load.
        int currentWorkload = 0;
        String baseLocation = null;
        if (fields.size() == TEAM_COLUMNS) {
            currentWorkload = fields.get(7).isBlank() ? 0 : parseInt(fields.get(7), "currentWorkload");
            baseLocation = blankToNull(fields.get(8));
        }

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
                    status, maxSimultaneous, currentWorkload, baseLocation);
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
        LocalDateTime reportedAt = reportedAtText.isBlank() ? null : parseTimestamp(reportedAtText);

        try {
            List<Equipment> requirements = parseEquipment(fields.get(7));
            Reporter reporter = new Reporter(reporterName, reporterContact, reporterEmail, reporterIsStaff);

            RescueIncident incident = new RescueIncident(incidentId, animalType, count, specialCondition,
                    condition, location, immediateDanger, requirements, reporter);

            if (priorityScore != null) {
                incident.setPriority(priorityScore, levelText);
            }
            if (!status.isBlank()) {
                incident.setStatus(status);
            }
            if (assignedTeamId != null) {
                incident.setAssignedTeamId(assignedTeamId.toUpperCase());
            }
            if (reportedAt != null) {
                incident.setReportedAt(reportedAt);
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
}
