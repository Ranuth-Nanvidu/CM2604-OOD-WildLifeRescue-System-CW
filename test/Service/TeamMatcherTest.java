package Service;

import Model.RescueIncident;
import Model.RescueTeam;
import TestSupport.TestData;
import Util.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static TestSupport.TestData.BASE_TIME;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Teams are filtered by (a) animal type, (b) skills, (c) equipment,
 * (d) availability and (e) workload, then ranked.
 */
class TeamMatcherTest {

    private TeamMatcher matcher;
    private RescueIncident injuredBird;   // needs BIRD_HANDLING + FIRST_AID, ANIMAL_CARRIER
    private RescueTeam birdTeam;          // T01: can do it
    private RescueTeam reptileTeam;       // T02: wrong animal type

    @BeforeEach
    void setUp() throws Exception {
        matcher = new TeamMatcher();
        injuredBird = TestData.injuredBird("INC-0001");
        birdTeam = TestData.birdTeam("T01");
        reptileTeam = TestData.reptileTeam("T02");
    }

    @Test
    @DisplayName("Only the team that meets every requirement is returned")
    void findsSuitableTeam() {
        assertEquals(List.of(birdTeam), matcher.findSuitableTeams(injuredBird, List.of(birdTeam, reptileTeam)));
        assertTrue(matcher.isSuitable(injuredBird, birdTeam));
        assertTrue(matcher.getUnsuitableReasons(injuredBird, birdTeam).isEmpty());
    }

    @Test
    @DisplayName("(a) Wrong animal type: team is excluded with a reason")
    void wrongAnimalType() {
        assertFalse(matcher.isSuitable(injuredBird, reptileTeam));
        assertTrue(matcher.getUnsuitableReasons(injuredBird, reptileTeam).contains("does not handle BIRD"));
    }

    @Test
    @DisplayName("(b) Missing skill: FIRST_AID is needed for an injured animal")
    void missingSkills() throws Exception {
        RescueTeam noFirstAid = TestData.team("T03", List.of("BIRD"), List.of("BIRD_HANDLING"),
                List.of("ANIMAL_CARRIER"), 2, Constants.AVAILABLE, 0, "");

        assertEquals(List.of("FIRST_AID"), matcher.findMissingSkills(injuredBird, noFirstAid));
        assertEquals(List.of("missing skills [FIRST_AID]"), matcher.getUnsuitableReasons(injuredBird, noFirstAid));
    }

    @Test
    @DisplayName("(b) Venomous reptile needs VENOM_SAFETY")
    void venomSkillRequired() throws Exception {
        RescueTeam noVenom = TestData.team("T03", List.of("REPTILE"),
                List.of("REPTILE_HANDLING", "EXTRACTION"), List.of("SNAKE_HOOK"), 2, Constants.AVAILABLE, 0, "");
        assertEquals(List.of("VENOM_SAFETY"), matcher.findMissingSkills(TestData.trappedSnake("INC-0002"), noVenom));
    }

    @Test
    @DisplayName("(c) Missing equipment is listed by name")
    void missingEquipment() throws Exception {
        RescueIncident needsGloves = TestData.incident("INC-0002", "BIRD", 1, false, "INJURED", "Park", false,
                BASE_TIME, "LADDER", "BITE_GLOVES");

        assertEquals(List.of("BITE_GLOVES"), matcher.findMissingEquipment(needsGloves, birdTeam));
        assertEquals(List.of("missing equipment [BITE_GLOVES]"), matcher.getUnsuitableReasons(needsGloves, birdTeam));
    }

    @Test
    @DisplayName("(d) An UNAVAILABLE team is excluded")
    void unavailableExcluded() throws Exception {
        birdTeam.setStatus(Constants.UNAVAILABLE);
        assertTrue(matcher.findSuitableTeams(injuredBird, List.of(birdTeam)).isEmpty());
        assertEquals(List.of("status is UNAVAILABLE"), matcher.getUnsuitableReasons(injuredBird, birdTeam));
    }

    @Test
    @DisplayName("(e) A team at maximum workload is excluded")
    void fullWorkloadExcluded() throws Exception {
        RescueTeam full = TestData.birdTeam("T03", 1, Constants.TEAM_ASSIGNED, 1, "");
        List<String> reasons = matcher.getUnsuitableReasons(injuredBird, full);

        assertTrue(reasons.contains("status is ASSIGNED"));
        assertTrue(reasons.contains("already handling 1 of 1 incidents"));
        assertFalse(matcher.isSuitable(injuredBird, full));
    }

    @Test
    @DisplayName("Every failing check is reported, not just the first")
    void allReasonsListed() {
        List<String> reasons = matcher.getUnsuitableReasons(injuredBird, reptileTeam);
        assertEquals(List.of("does not handle BIRD", "missing skills [BIRD_HANDLING]"), reasons);
    }

    @Test
    @DisplayName("Ranking: lower current workload comes first")
    void rankByWorkload() throws Exception {
        RescueTeam busy = TestData.birdTeam("T01", 3, Constants.AVAILABLE, 1, "Kollupitiya");
        RescueTeam idle = TestData.birdTeam("T09", 3, Constants.AVAILABLE, 0, "Kandy");

        assertEquals(List.of(idle, busy), matcher.findSuitableTeams(injuredBird, List.of(busy, idle)));
    }

    @Test
    @DisplayName("Ranking: with equal workload, a nearby team comes first")
    void rankByNearness() throws Exception {
        RescueTeam far = TestData.birdTeam("T04", 2, Constants.AVAILABLE, 0, "Kandy");
        RescueTeam near = TestData.birdTeam("T05", 2, Constants.AVAILABLE, 0, "kollupitiya");

        assertEquals(List.of(near, far), matcher.findSuitableTeams(injuredBird, List.of(far, near)));
    }

    @Test
    @DisplayName("Ranking: with equal workload and distance, team ID decides")
    void rankById() throws Exception {
        RescueTeam t07 = TestData.birdTeam("T07", 2, Constants.AVAILABLE, 0, "");
        RescueTeam t06 = TestData.birdTeam("T06", 2, Constants.AVAILABLE, 0, "");

        assertEquals(List.of(t06, t07), matcher.findSuitableTeams(injuredBird, List.of(t07, t06)));
    }

    @Test
    @DisplayName("findBestTeam returns the top-ranked team, or null when none fit")
    void findBestTeam() throws Exception {
        RescueTeam busy = TestData.birdTeam("T01", 3, Constants.AVAILABLE, 2, "");
        RescueTeam idle = TestData.birdTeam("T02", 3, Constants.AVAILABLE, 0, "");

        assertEquals(idle, matcher.findBestTeam(injuredBird, List.of(busy, idle)));
        assertNull(matcher.findBestTeam(injuredBird, List.of(reptileTeam)));
    }

    @Test
    @DisplayName("Null or empty input gives an empty list, not an exception")
    void nullAndEmptyInput() {
        assertTrue(matcher.findSuitableTeams(null, List.of(birdTeam)).isEmpty());
        assertTrue(matcher.findSuitableTeams(injuredBird, null).isEmpty());
        assertTrue(matcher.findSuitableTeams(injuredBird, List.of()).isEmpty());
    }
}