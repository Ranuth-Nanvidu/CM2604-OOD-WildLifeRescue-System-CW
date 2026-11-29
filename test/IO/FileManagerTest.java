package IO;

import Model.RescueIncident;
import Model.RescueTeam;
import TestSupport.TestData;
import Util.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static TestSupport.TestData.BASE_TIME;
import static org.junit.jupiter.api.Assertions.*;

/**
 * File integrity tests: save -> reload -> compare, bad rows are skipped without
 * stopping the load, and saving never leaves temporary files behind.
 */
class FileManagerTest {

    @TempDir
    Path tempDir;

    private Path teamsFile;
    private Path incidentsFile;
    private Path reportsDir;
    private FileManager fileManager;

    @BeforeEach
    void setUp() throws Exception {
        teamsFile = tempDir.resolve("Data").resolve("teams.csv");
        incidentsFile = tempDir.resolve("Data").resolve("incidents.csv");
        reportsDir = tempDir.resolve("Reports");
        fileManager = new FileManager(teamsFile, incidentsFile, reportsDir);
    }

    private static Map<String, RescueIncident> byId(List<RescueIncident> incidents) {
        return incidents.stream().collect(Collectors.toMap(RescueIncident::getIncidentId, Function.identity()));
    }

    @Test
    @DisplayName("Constructor creates the data and report folders")
    void createsFolders() {
        assertTrue(Files.isDirectory(tempDir.resolve("Data")));
        assertTrue(Files.isDirectory(reportsDir));
        assertEquals(teamsFile, fileManager.getTeamsFile());
        assertEquals(incidentsFile, fileManager.getIncidentsFile());
        assertEquals(reportsDir, fileManager.getReportsDir());
    }

    @Test
    @DisplayName("Incidents: save -> load gives back identical data (file integrity)")
    void incidentRoundTrip() throws Exception {
        RescueIncident assigned = TestData.injuredBird("INC-0001");
        assigned.setPriority(99, "CRITICAL");
        assigned.assignTeam("T01");

        RescueIncident completed = TestData.incident("INC-0002", "REPTILE", 2, false, "TRAPPED",
                "Near \"Old\" Bridge, Kandy", false, BASE_TIME.plusMinutes(5), "SNAKE_HOOK", "BITE_GLOVES");
        completed.setPriority(43, "MEDIUM");
        completed.assignTeam("T02");
        completed.setStatus(Constants.COMPLETED);

        RescueIncident unassessed = TestData.displacedMammal("INC-0003");

        fileManager.saveIncidents(List.of(unassessed, completed, assigned));
        Map<String, RescueIncident> loaded = byId(fileManager.loadIncidents());

        assertEquals(3, loaded.size());
        assertTrue(fileManager.getLastLoadWarnings().isEmpty(), fileManager.getLastLoadWarnings().toString());

        RescueIncident a = loaded.get("INC-0001");
        assertEquals(Constants.ASSIGNED, a.getStatus());
        assertEquals("T01", a.getAssignedTeamId());
        assertEquals(99, a.getPriorityScore());
        assertEquals("Galle Road, Kollupitiya", a.getLocation());
        assertEquals(BASE_TIME, a.getReportedAt());
        assertEquals("amelia@example.com", a.getReporter().getEmail());

        RescueIncident c = loaded.get("INC-0002");
        assertTrue(c.isCompleted());
        assertEquals("T02", c.getAssignedTeamId());
        assertEquals("Near \"Old\" Bridge, Kandy", c.getLocation());
        assertEquals(completed.getSpecialRequirements(), c.getSpecialRequirements());
        assertEquals(completed.getRequiredSkills(), c.getRequiredSkills()); // non-venomous survived

        RescueIncident u = loaded.get("INC-0003");
        assertFalse(u.isPriorityAssessed());
        assertEquals(Constants.REPORTED, u.getStatus());
    }

    @Test
    @DisplayName("Teams: save -> load keeps status, workload, members and base location")
    void teamRoundTrip() throws Exception {
        RescueTeam busy = TestData.birdTeam("T01", 2, Constants.TEAM_ASSIGNED, 2, "Colombo 03, Kollupitiya");
        RescueTeam off = TestData.reptileTeam("T02");
        off.setStatus(Constants.UNAVAILABLE);

        fileManager.saveTeams(List.of(off, busy));
        List<RescueTeam> loaded = fileManager.loadTeams();

        assertEquals(2, loaded.size());
        RescueTeam t01 = loaded.get(0);           // saved in ID order
        assertEquals("T01", t01.getTeamId());
        assertEquals(Constants.TEAM_ASSIGNED, t01.getStatus());
        assertEquals(2, t01.getCurrentWorkload());
        assertEquals(busy.getMembers(), t01.getMembers());
        assertEquals(busy.getSkills(), t01.getSkills());
        assertEquals("Colombo 03, Kollupitiya", t01.getBaseLocation());
        assertEquals(Constants.UNAVAILABLE, loaded.get(1).getStatus());
    }

    @Test
    @DisplayName("Saved file has the header first and rows sorted by ID")
    void fileLayout() throws Exception {
        fileManager.saveIncidents(List.of(TestData.injuredBird("INC-0003"), TestData.injuredBird("INC-0001")));
        List<String> lines = Files.readAllLines(incidentsFile);

        assertEquals(RescueIncident.CSV_HEADER, lines.get(0));
        assertEquals(3, lines.size());
        assertTrue(lines.get(1).startsWith("INC-0001,"));
        assertTrue(lines.get(2).startsWith("INC-0003,"));
    }

    @Test
    @DisplayName("Saving replaces the old file and leaves no .tmp files behind")
    void saveReplacesAndCleansUp() throws Exception {
        fileManager.saveIncidents(List.of(TestData.injuredBird("INC-0001"), TestData.injuredBird("INC-0002")));
        fileManager.saveIncidents(List.of(TestData.injuredBird("INC-0001")));

        assertEquals(1, fileManager.loadIncidents().size());
        try (Stream<Path> files = Files.list(incidentsFile.getParent())) {
            assertTrue(files.noneMatch(p -> p.getFileName().toString().endsWith(".tmp")));
        }
    }

    @Test
    @DisplayName("Bad rows are skipped with a warning; good rows still load")
    void badRowsSkipped() throws Exception {
        String good1 = TestData.injuredBird("INC-0001").toCsvRow();
        String badType = good1.replace("INC-0001,BIRD", "INC-0002,DRAGON");
        String good2 = TestData.trappedSnake("INC-0003").toCsvRow();
        String duplicate = TestData.displacedMammal("INC-0001").toCsvRow();
        String tooShort = "INC-0004,BIRD,1";

        Files.write(incidentsFile, List.of(
                RescueIncident.CSV_HEADER, // line 1
                good1,                     // line 2
                badType,                   // line 3 -> skipped
                "# a comment",             // line 4 -> ignored
                "",                        // line 5 -> ignored
                good2,                     // line 6
                duplicate,                 // line 7 -> skipped
                tooShort                   // line 8 -> skipped
        ), StandardCharsets.UTF_8);

        List<RescueIncident> loaded = fileManager.loadIncidents();
        List<String> warnings = fileManager.getLastLoadWarnings();

        assertEquals(List.of("INC-0001", "INC-0003"),
                loaded.stream().map(RescueIncident::getIncidentId).collect(Collectors.toList()));
        assertEquals(3, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).contains("line 3"));
        assertTrue(warnings.get(1).contains("line 7") && warnings.get(1).contains("duplicate"));
        assertTrue(warnings.get(2).contains("line 8"));
    }

    @Test
    @DisplayName("A file without a header, or with an Excel BOM, still loads")
    void headerlessAndBomFiles() throws Exception {
        String row = TestData.injuredBird("INC-0001").toCsvRow();

        Files.write(incidentsFile, List.of(row), StandardCharsets.UTF_8);
        assertEquals(1, fileManager.loadIncidents().size());

        Files.write(incidentsFile, List.of("﻿" + RescueIncident.CSV_HEADER, row), StandardCharsets.UTF_8);
        assertEquals(1, fileManager.loadIncidents().size());
        assertTrue(fileManager.getLastLoadWarnings().isEmpty());
    }

    @Test
    @DisplayName("Warnings are replaced, not accumulated, on the next load")
    void warningsReset() throws Exception {
        Files.write(incidentsFile, List.of(RescueIncident.CSV_HEADER, "garbage"), StandardCharsets.UTF_8);
        fileManager.loadIncidents();
        assertEquals(1, fileManager.getLastLoadWarnings().size());

        fileManager.saveIncidents(List.of(TestData.injuredBird("INC-0001")));
        fileManager.loadIncidents();
        assertTrue(fileManager.getLastLoadWarnings().isEmpty());
    }

    @Test
    @DisplayName("Loading a missing file throws IOException for the caller to handle")
    void missingFile() {
        assertThrows(IOException.class, () -> fileManager.loadTeams(tempDir.resolve("nope.csv")));
        assertThrows(IOException.class, () -> fileManager.loadIncidents());
    }

    @Test
    @DisplayName("Bad team rows are skipped; good ones load")
    void badTeamRowsSkipped() throws Exception {
        Files.write(teamsFile, List.of(
                RescueTeam.CSV_HEADER,
                TestData.birdTeam("T01").toCsvRow(),
                "T02,M01:Oliver Grant:0771234567:LEAD,DRAGON,BIRD_HANDLING,,AVAILABLE,1,0,"
        ), StandardCharsets.UTF_8);

        assertEquals(1, fileManager.loadTeams().size());
        assertEquals(1, fileManager.getLastLoadWarnings().size());
        assertTrue(fileManager.getLastLoadWarnings().get(0).startsWith("teams.csv line 3 skipped"));
    }

    @Test
    @DisplayName("generateReport writes a timestamped .txt file into the reports folder")
    void generateReport() throws Exception {
        RescueIncident done = TestData.injuredBird("INC-0001");
        done.assignTeam("T01");
        done.setStatus(Constants.COMPLETED);

        Path report = fileManager.generateReport(List.of(done, TestData.trappedSnake("INC-0002")));

        assertEquals(reportsDir, report.getParent());
        assertTrue(report.getFileName().toString().matches("rescue_report_\\d{4}-\\d{2}-\\d{2}_\\d{6}\\.txt"));
        String text = Files.readString(report);
        assertTrue(text.contains("RESCUE REPORT"));
        assertTrue(text.contains("INC-0001") && text.contains("INC-0002"));
    }
}
