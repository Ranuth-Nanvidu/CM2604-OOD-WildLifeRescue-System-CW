package Service;

import Exceptions.InvalidAnimalTypeException;
import Exceptions.InvalidTeamException;
import Exceptions.MissingEquipmentException;
import Exceptions.MissingLocationException;
import Exceptions.RescueSystemException;
import Exceptions.TeamUnavailableException;
import IO.FileManager;
import Model.RescueIncident;
import Model.RescueTeam;
import TestSupport.TestData;
import Util.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration-style tests for the full workflow:
 * report -> assess -> suggest -> assign -> update status, with saving to CSV.
 * Uses a JUnit temporary folder, so the real Data/ files are never touched.
 */
class RescueCoordinatorTest {

    @TempDir
    Path tempDir;

    private IncidentManager manager;
    private FileManager fileManager;
    private RescueCoordinator coordinator;
    private RescueTeam birdTeam;     // T01, max 2, base Kollupitiya
    private RescueTeam reptileTeam;  // T02

    @BeforeEach
    void setUp() throws Exception {
        manager = new IncidentManager();
        fileManager = new FileManager(tempDir.resolve("teams.csv"), tempDir.resolve("incidents.csv"),
                tempDir.resolve("reports"));
        coordinator = new RescueCoordinator(manager, new TeamMatcher(), new PriorityCalculator(), fileManager);

        birdTeam = TestData.birdTeam("T01");
        reptileTeam = TestData.reptileTeam("T02");
        manager.addTeam(birdTeam);
        manager.addTeam(reptileTeam);
    }

    // Reports the standard injured bird (needs T01). Priority 99 CRITICAL.
    private RescueIncident reportBird() throws Exception {
        return coordinator.reportIncident("BIRD", 1, true, "INJURED", "Galle Road, Kollupitiya", true,
                TestData.equipment("ANIMAL_CARRIER"), TestData.reporter());
    }

    // Reports a venomous snake needing BITE_GLOVES, which no team carries.
    private RescueIncident reportUnmatchableSnake() throws Exception {
        return coordinator.reportIncident("REPTILE", 1, true, "TRAPPED", "Nugegoda", false,
                TestData.equipment("BITE_GLOVES"), TestData.reporter());
    }

    @Test
    @DisplayName("Constructor rejects missing collaborators")
    void constructorValidation() {
        TeamMatcher matcher = new TeamMatcher();
        PriorityCalculator calc = new PriorityCalculator();
        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> new RescueCoordinator(null, matcher, calc, fileManager)),
                () -> assertThrows(IllegalArgumentException.class, () -> new RescueCoordinator(manager, null, calc, fileManager)),
                () -> assertThrows(IllegalArgumentException.class, () -> new RescueCoordinator(manager, matcher, null, fileManager)),
                () -> assertThrows(IllegalArgumentException.class, () -> new RescueCoordinator(manager, matcher, calc, null))
        );
    }

    // ---- Report + assess ----
    @Test
    @DisplayName("reportIncident creates, scores, stores and saves the incident")
    void reportIncident() throws Exception {
        RescueIncident incident = reportBird();

        assertEquals("INC-0001", incident.getIncidentId());
        assertEquals(99, incident.getPriorityScore());
        assertEquals(Constants.CRITICAL, incident.getPriorityLevel());
        assertSame(incident, manager.getIncident("INC-0001"));

        Path csv = tempDir.resolve("incidents.csv");
        assertTrue(Files.exists(csv));
        assertTrue(Files.readString(csv).contains("INC-0001"));
    }

    @Test
    @DisplayName("Invalid reports are rejected and nothing is stored")
    void invalidReportRejected() {
        assertThrows(MissingLocationException.class, () -> coordinator.reportIncident("BIRD", 1, false,
                "INJURED", " ", false, List.of(), TestData.reporter()));
        assertThrows(InvalidAnimalTypeException.class, () -> coordinator.reportIncident("DRAGON", 1, false,
                "INJURED", "Park", false, List.of(), TestData.reporter()));
        assertEquals(0, manager.getIncidentCount());
    }

    @Test
    @DisplayName("assessPriority and explainPriority work on stored incidents")
    void assessAndExplain() throws Exception {
        reportBird();
        assertEquals(99, coordinator.assessPriority("inc-0001").getPriorityScore());
        assertTrue(coordinator.explainPriority("INC-0001").endsWith("= 99 (CRITICAL)"));
        assertThrows(RescueSystemException.class, () -> coordinator.assessPriority("INC-0404"));
    }

    // ---- Suggest teams ----
    @Test
    @DisplayName("suggestTeams returns only suitable teams")
    void suggestTeams() throws Exception {
        reportBird();
        assertEquals(List.of(birdTeam), coordinator.suggestTeams("INC-0001"));
    }

    @Test
    @DisplayName("No suitable team: incident becomes PENDING_ASSIGNMENT with explanations")
    void noSuitableTeam() throws Exception {
        RescueIncident snake = reportUnmatchableSnake();

        assertTrue(coordinator.suggestTeams(snake.getIncidentId()).isEmpty());
        assertEquals(Constants.PENDING_ASSIGNMENT, snake.getStatus());

        String why = coordinator.explainNoMatch(snake.getIncidentId());
        assertTrue(why.contains("T01: ") && why.contains("does not handle REPTILE"), why);
        assertTrue(why.contains("T02: ") && why.contains("missing equipment [BITE_GLOVES]"), why);
    }

    // ---- Assign ----
    @Test
    @DisplayName("assignTeam updates incident and team, and saves both files")
    void assignTeamSuccess() throws Exception {
        reportBird();
        coordinator.assignTeam("INC-0001", "t01");

        RescueIncident incident = manager.getIncident("INC-0001");
        assertEquals(Constants.ASSIGNED, incident.getStatus());
        assertEquals("T01", incident.getAssignedTeamId());
        assertEquals(1, birdTeam.getCurrentWorkload());

        // Reload from disk to prove the assignment was persisted.
        RescueIncident reloaded = fileManager.loadIncidents().get(0);
        assertEquals(Constants.ASSIGNED, reloaded.getStatus());
        assertEquals("T01", reloaded.getAssignedTeamId());
        RescueTeam reloadedTeam = fileManager.loadTeams().stream()
                .filter(t -> t.getTeamId().equals("T01")).findFirst().orElseThrow();
        assertEquals(1, reloadedTeam.getCurrentWorkload());
    }

    @Test
    @DisplayName("Assigning an UNAVAILABLE team throws TeamUnavailableException")
    void assignUnavailableTeam() throws Exception {
        reportBird();
        coordinator.updateTeamStatus("T01", Constants.UNAVAILABLE);

        TeamUnavailableException e = assertThrows(TeamUnavailableException.class,
                () -> coordinator.assignTeam("INC-0001", "T01"));
        assertEquals("T01", e.getTeamId());
        assertEquals(Constants.REPORTED, manager.getIncident("INC-0001").getStatus());
        assertEquals(0, birdTeam.getCurrentWorkload());
    }

    @Test
    @DisplayName("A team at maximum workload cannot be assigned again")
    void assignFullTeam() throws Exception {
        RescueTeam single = TestData.birdTeam("T03", 1, Constants.AVAILABLE, 0, "");
        manager.addTeam(single);
        reportBird();
        reportBird();

        coordinator.assignTeam("INC-0001", "T03");
        assertThrows(TeamUnavailableException.class, () -> coordinator.assignTeam("INC-0002", "T03"));
        assertEquals(1, single.getCurrentWorkload());
        assertEquals(Constants.REPORTED, manager.getIncident("INC-0002").getStatus());
    }

    @Test
    @DisplayName("Team that does not handle the animal type throws InvalidTeamException")
    void assignWrongAnimalType() throws Exception {
        reportBird();
        assertThrows(InvalidTeamException.class, () -> coordinator.assignTeam("INC-0001", "T02"));
    }

    @Test
    @DisplayName("Team missing a required skill throws InvalidTeamException naming the skill")
    void assignMissingSkill() throws Exception {
        manager.addTeam(TestData.team("T04", List.of("BIRD"), List.of("BIRD_HANDLING"),
                List.of("ANIMAL_CARRIER"), 2, Constants.AVAILABLE, 0, ""));
        reportBird();

        InvalidTeamException e = assertThrows(InvalidTeamException.class,
                () -> coordinator.assignTeam("INC-0001", "T04"));
        assertTrue(e.getMessage().contains("FIRST_AID"));
    }

    @Test
    @DisplayName("Team missing equipment throws MissingEquipmentException")
    void assignMissingEquipment() throws Exception {
        manager.addTeam(TestData.team("T05", List.of("BIRD"), List.of("BIRD_HANDLING", "FIRST_AID"),
                List.of("LADDER"), 2, Constants.AVAILABLE, 0, ""));
        reportBird();

        MissingEquipmentException e = assertThrows(MissingEquipmentException.class,
                () -> coordinator.assignTeam("INC-0001", "T05"));
        assertEquals(List.of("ANIMAL_CARRIER"), e.getMissingEquipment());
        assertEquals("T05", e.getTeamId());
    }

    @Test
    @DisplayName("An already-assigned incident cannot be assigned again")
    void assignTwice() throws Exception {
        reportBird();
        coordinator.assignTeam("INC-0001", "T01");

        RescueSystemException e = assertThrows(RescueSystemException.class,
                () -> coordinator.assignTeam("INC-0001", "T01"));
        assertTrue(e.getMessage().contains("ASSIGNED"));
        assertEquals(1, birdTeam.getCurrentWorkload());
    }

    @Test
    @DisplayName("Unknown incident or team IDs are rejected")
    void assignUnknownIds() throws Exception {
        reportBird();
        assertThrows(InvalidTeamException.class, () -> coordinator.assignTeam("INC-0001", "T99"));
        assertThrows(RescueSystemException.class, () -> coordinator.assignTeam("INC-0404", "T01"));
    }

    @Test
    @DisplayName("A PENDING_ASSIGNMENT incident can be assigned once a team is free")
    void pendingIncidentCanBeAssigned() throws Exception {
        coordinator.updateTeamStatus("T01", Constants.UNAVAILABLE);
        reportBird();
        assertTrue(coordinator.suggestTeams("INC-0001").isEmpty());
        assertEquals(Constants.PENDING_ASSIGNMENT, manager.getIncident("INC-0001").getStatus());

        coordinator.updateTeamStatus("T01", Constants.AVAILABLE);
        coordinator.assignTeam("INC-0001", "T01");
        assertEquals(Constants.ASSIGNED, manager.getIncident("INC-0001").getStatus());
    }

    @Test
    @DisplayName("autoAssign picks the best team; returns null when none fit")
    void autoAssign() throws Exception {
        reportBird();
        RescueIncident snake = reportUnmatchableSnake();

        assertEquals(birdTeam, coordinator.autoAssign("INC-0001"));
        assertEquals("T01", manager.getIncident("INC-0001").getAssignedTeamId());

        assertNull(coordinator.autoAssign(snake.getIncidentId()));
        assertEquals(Constants.PENDING_ASSIGNMENT, snake.getStatus());
    }

    // ---- Update status ----
    @Test
    @DisplayName("Full lifecycle: ASSIGNED -> IN_PROGRESS -> COMPLETED frees the team")
    void fullLifecycle() throws Exception {
        reportBird();
        coordinator.assignTeam("INC-0001", "T01");
        coordinator.updateStatus("INC-0001", "in_progress");
        assertEquals(1, birdTeam.getCurrentWorkload());

        coordinator.updateStatus("INC-0001", Constants.COMPLETED);
        RescueIncident incident = manager.getIncident("INC-0001");
        assertTrue(incident.isCompleted());
        assertEquals("T01", incident.getAssignedTeamId(), "completed incident keeps its team for the report");
        assertEquals(0, birdTeam.getCurrentWorkload());
    }

    @Test
    @DisplayName("A full team becomes AVAILABLE again after completing an incident")
    void completionReopensFullTeam() throws Exception {
        RescueTeam single = TestData.birdTeam("T03", 1, Constants.AVAILABLE, 0, "");
        manager.addTeam(single);
        reportBird();

        coordinator.assignTeam("INC-0001", "T03");
        assertEquals(Constants.TEAM_ASSIGNED, single.getStatus());

        coordinator.updateStatus("INC-0001", Constants.COMPLETED);
        assertEquals(Constants.AVAILABLE, single.getStatus());
    }

    @Test
    @DisplayName("Team withdraws: ASSIGNED -> PENDING_ASSIGNMENT releases the team")
    void teamWithdraws() throws Exception {
        reportBird();
        coordinator.assignTeam("INC-0001", "T01");
        coordinator.updateStatus("INC-0001", Constants.PENDING_ASSIGNMENT);

        RescueIncident incident = manager.getIncident("INC-0001");
        assertEquals(Constants.PENDING_ASSIGNMENT, incident.getStatus());
        assertNull(incident.getAssignedTeamId());
        assertEquals(0, birdTeam.getCurrentWorkload());
    }

    @Test
    @DisplayName("Illegal status changes are rejected")
    void illegalTransitions() throws Exception {
        reportBird();
        assertThrows(RescueSystemException.class, () -> coordinator.updateStatus("INC-0001", Constants.COMPLETED));
        RescueSystemException hint = assertThrows(RescueSystemException.class,
                () -> coordinator.updateStatus("INC-0001", Constants.ASSIGNED));
        assertTrue(hint.getMessage().contains("Find & assign team"));

        coordinator.assignTeam("INC-0001", "T01");
        coordinator.updateStatus("INC-0001", Constants.COMPLETED);
        assertThrows(RescueSystemException.class, () -> coordinator.updateStatus("INC-0001", Constants.IN_PROGRESS));
    }

    @Test
    @DisplayName("Unknown, blank or null status is rejected")
    void invalidStatusValues() throws Exception {
        reportBird();
        assertThrows(RescueSystemException.class, () -> coordinator.updateStatus("INC-0001", "CLOSED"));
        assertThrows(RescueSystemException.class, () -> coordinator.updateStatus("INC-0001", " "));
        assertThrows(RescueSystemException.class, () -> coordinator.updateStatus("INC-0001", null));
    }

    // ---- Teams and report ----
    @Test
    @DisplayName("registerTeam stores and saves the team; duplicates are rejected")
    void registerTeam() throws Exception {
        coordinator.registerTeam(TestData.birdTeam("T10"));

        assertTrue(manager.containsTeam("T10"));
        assertTrue(Files.readString(tempDir.resolve("teams.csv")).contains("T10,"));
        assertThrows(InvalidTeamException.class, () -> coordinator.registerTeam(TestData.birdTeam("T10")));
    }

    @Test
    @DisplayName("generateReport writes a report file listing the incidents")
    void generateReport() throws Exception {
        reportBird();
        coordinator.assignTeam("INC-0001", "T01");
        coordinator.updateStatus("INC-0001", Constants.COMPLETED);
        reportUnmatchableSnake();

        Path report = Path.of(coordinator.generateReport());
        assertTrue(Files.exists(report));
        assertTrue(report.startsWith(tempDir.resolve("reports")));
        String text = Files.readString(report);
        assertTrue(text.contains("COMPLETED INCIDENTS (1)"), text);
        assertTrue(text.contains("PENDING INCIDENTS (1)"), text);
    }

    @Test
    @DisplayName("saveAll then reload gives back the same incidents and team workloads")
    void saveAllRoundTrip() throws Exception {
        reportBird();
        reportBird();
        coordinator.assignTeam("INC-0002", "T01");
        coordinator.saveAll();

        Map<String, RescueIncident> reloaded = fileManager.loadIncidents().stream()
                .collect(Collectors.toMap(RescueIncident::getIncidentId, Function.identity()));
        assertEquals(2, reloaded.size());
        assertEquals(Constants.REPORTED, reloaded.get("INC-0001").getStatus());
        assertEquals(Constants.ASSIGNED, reloaded.get("INC-0002").getStatus());
        assertEquals(99, reloaded.get("INC-0002").getPriorityScore());
        assertTrue(fileManager.getLastLoadWarnings().isEmpty());
    }
}
