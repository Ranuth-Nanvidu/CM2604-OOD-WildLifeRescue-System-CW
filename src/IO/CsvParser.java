package IO;

import Exceptions.RescueSystemException;
import Model.Animal.AnimalFactory;
import Model.Equipment;
import Model.RescueTeam;
import Model.TeamMember;

import java.time.format.DateTimeFormatter;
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
}
