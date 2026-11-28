package TestSupport;

import Exceptions.RescueSystemException;
import Model.Equipment;
import Model.Reporter;
import Model.RescueIncident;
import Model.RescueTeam;
import Model.TeamMember;
import Util.Constants;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Shared test fixtures so every test class builds incidents and teams the same way.
 * Not a test class itself (no @Test methods).
 */
public final class TestData {

    // A fixed report time keeps sorting and CSV round-trip tests deterministic.
    public static final LocalDateTime BASE_TIME = LocalDateTime.of(2026, 11, 25, 9, 0);

    private TestData() {
    }

    // ---- People ----
    public static Reporter reporter() throws RescueSystemException {
        return new Reporter("Amelia Scott", "0771212121", "amelia@example.com", false);
    }

    public static TeamMember member(String id, String name) throws RescueSystemException {
        return new TeamMember(id, name, "0771234567", "GENERAL_RESCUER");
    }

    public static List<TeamMember> members(String... ids) throws RescueSystemException {
        List<TeamMember> list = new ArrayList<>();
        for (int i = 0; i < ids.length; i++) {
            list.add(member(ids[i], "Member " + (char) ('A' + i)));
        }
        return list;
    }

    // ---- Equipment ----
    public static List<Equipment> equipment(String... names) throws RescueSystemException {
        List<Equipment> list = new ArrayList<>();
        for (String name : names) {
            list.add(new Equipment(name));
        }
        return list;
    }

    // ---- Incidents ----
    // Full control over every field that affects priority and matching.
    public static RescueIncident incident(String id, String animalType, int count, boolean special,
                                          String condition, String location, boolean danger,
                                          LocalDateTime reportedAt, String... equipmentNames)
            throws RescueSystemException {
        return new RescueIncident(id, animalType, count, special, condition, location, danger,
                equipment(equipmentNames), reporter(), reportedAt);
    }

    /**
     * Grounded bird, injured, immediate danger on Galle Road, needs an ANIMAL_CARRIER.
     * Priority = 30 + 30 + 4 + 20 + 15 = 99 (CRITICAL).
     */
    public static RescueIncident injuredBird(String id) throws RescueSystemException {
        return incident(id, "BIRD", 1, true, Constants.INJURED, "Galle Road, Kollupitiya", true,
                BASE_TIME, "ANIMAL_CARRIER");
    }

    /**
     * Venomous reptile, trapped, immediate danger, needs SNAKE_HOOK.
     * Priority = 25 + 30 + 4 + 0 + 6 = 65 (HIGH).
     */
    public static RescueIncident trappedSnake(String id) throws RescueSystemException {
        return incident(id, "REPTILE", 1, true, Constants.TRAPPED, "Dehiwala Junction, near the canal", true,
                BASE_TIME, "SNAKE_HOOK");
    }

    /**
     * Mammal without dependent young, displaced, no danger, quiet location.
     * Priority = 10 + 0 + 4 + 0 + 8 = 22 (LOW).
     */
    public static RescueIncident displacedMammal(String id) throws RescueSystemException {
        return incident(id, "MAMMAL", 1, false, Constants.DISPLACED, "Independence Square", false, BASE_TIME);
    }

    // ---- Teams ----
    public static RescueTeam team(String id, List<String> categories, List<String> skills,
                                  List<String> equipmentNames, int max, String status,
                                  int workload, String baseLocation) throws RescueSystemException {
        return new RescueTeam(id, members(id + "-M1", id + "-M2"), categories, skills,
                equipment(equipmentNames.toArray(new String[0])), max, status, workload, baseLocation);
    }

    // Handles birds and mammals, has FIRST_AID and EXTRACTION, carries an ANIMAL_CARRIER. Max 2.
    public static RescueTeam birdTeam(String id) throws RescueSystemException {
        return birdTeam(id, 2, Constants.AVAILABLE, 0, "Kollupitiya");
    }

    public static RescueTeam birdTeam(String id, int max, String status, int workload, String base)
            throws RescueSystemException {
        return team(id,
                List.of("BIRD", "MAMMAL"),
                List.of("BIRD_HANDLING", "MAMMAL_HANDLING", "FIRST_AID", "EXTRACTION"),
                List.of("LADDER", "NET", "ANIMAL_CARRIER"),
                max, status, workload, base);
    }

    // Handles reptiles only, venom trained, carries SNAKE_HOOK and ANIMAL_CARRIER. Max 2.
    public static RescueTeam reptileTeam(String id) throws RescueSystemException {
        return team(id,
                List.of("REPTILE"),
                List.of("REPTILE_HANDLING", "VENOM_SAFETY", "EXTRACTION", "FIRST_AID"),
                List.of("SNAKE_HOOK", "ANIMAL_CARRIER"),
                2, Constants.AVAILABLE, 0, "Dehiwala");
    }

    // ---- incoming_reports.csv lines ----
    // A valid 11-column incoming report line (BIRD, injured, Galle Road).
    public static String incomingBirdLine(String reporterName) {
        return "BIRD,1,true,INJURED,\"Galle Road, Kollupitiya\",true,ANIMAL_CARRIER,"
                + reporterName + ",0771212121,,false";
    }
}
