package Concurrency;

import Concurrency.ConcurrentTaskRunner.BatchResult;
import Exceptions.InvalidPriorityException;
import Exceptions.RescueSystemException;
import Model.RescueIncident;
import Model.RescueTeam;
import Service.IncidentManager;
import Service.PriorityCalculator;
import Service.TeamMatcher;
import TestSupport.TestData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Concurrency tests: many tasks on a shared thread pool,
 * unique IDs under contention, and failures that don't stop the batch.
 */
class ConcurrentTaskRunnerTest {

    @TempDir
    Path tempDir;

    private IncidentManager manager;
    private PriorityCalculator calculator;
    private TeamMatcher matcher;
    private ConcurrentTaskRunner runner;

    @BeforeEach
    void setUp() {
        manager = new IncidentManager();
        calculator = new PriorityCalculator();
        matcher = new TeamMatcher();
        runner = new ConcurrentTaskRunner(manager, calculator, matcher, 4);
    }

    @AfterEach
    void tearDown() {
        runner.shutdown();
    }

    // Header followed by n valid report lines, each from a different reporter.
    private static List<String> validReportFile(int n) {
        List<String> lines = new ArrayList<>();
        lines.add(ReportProcessor.INCOMING_HEADER);
        for (int i = 0; i < n; i++) {
            lines.add(TestData.incomingBirdLine("Reporter " + (char) ('A' + i % 26)));
        }
        return lines;
    }

    // ---- Incoming reports ----
    @Test
    @DisplayName("100 reports processed in parallel give 100 unique, gap-free IDs")
    void hundredReportsUniqueIds() throws Exception {
        BatchResult<RescueIncident> result = runner.processIncomingReports(validReportFile(100), "incoming.csv");

        assertEquals(100, result.getSuccessCount());
        assertFalse(result.hasFailures(), result.getFailures().toString());
        assertEquals(100, manager.getIncidentCount());

        Set<String> ids = result.getSucceeded().stream()
                .map(RescueIncident::getIncidentId).collect(Collectors.toSet());
        Set<String> expected = IntStream.rangeClosed(1, 100)
                .mapToObj(i -> String.format("INC-%04d", i)).collect(Collectors.toSet());
        assertEquals(expected, ids);
        assertTrue(result.getSucceeded().stream().allMatch(RescueIncident::isPriorityAssessed));
    }

    @Test
    @DisplayName("Header, blank and comment lines are skipped; bad lines fail alone, with file line numbers")
    void mixedFile() throws Exception {
        List<String> lines = List.of(
                ReportProcessor.INCOMING_HEADER,                                               // 1
                TestData.incomingBirdLine("Amelia Scott"),                                     // 2
                "",                                                                            // 3
                "# reports from the night shift",                                              // 4
                "DRAGON,1,true,INJURED,Galle Road,true,,Amelia Scott,0771212121,,false",       // 5 bad
                TestData.incomingBirdLine("Ashan Perera"),                                     // 6
                "BIRD,1,true"                                                                  // 7 bad
        );

        BatchResult<RescueIncident> result = runner.processIncomingReports(lines, "incoming.csv");

        assertEquals(2, result.getSuccessCount());
        assertEquals(2, result.getFailureCount());
        assertTrue(result.getFailures().get(0).startsWith("incoming.csv line 5: "), result.getFailures().toString());
        assertTrue(result.getFailures().get(1).startsWith("incoming.csv line 7: "), result.getFailures().toString());
        assertEquals(2, manager.getIncidentCount());
    }

    @Test
    @DisplayName("Reading from a real file works; a null path throws IOException")
    void processFromFile() throws Exception {
        Path file = tempDir.resolve("incoming_reports.csv");
        Files.write(file, validReportFile(5), StandardCharsets.UTF_8);

        assertEquals(5, runner.processIncomingReports(file).getSuccessCount());
        assertThrows(IOException.class, () -> runner.processIncomingReports((Path) null));
    }

    @Test
    @DisplayName("Null or empty input gives an empty result")
    void emptyInput() throws Exception {
        assertEquals(0, runner.processIncomingReports((List<String>) null, "x").getSuccessCount());
        assertEquals(0, runner.processIncomingReports(List.of(ReportProcessor.INCOMING_HEADER), "x").getSuccessCount());
    }

    // ---- Priorities ----
    @Test
    @DisplayName("assessPriorities scores every incident on worker threads, not the caller's thread")
    void assessOnWorkerThreads() throws Exception {
        Set<String> threadNames = ConcurrentHashMap.newKeySet();
        PriorityCalculator recording = new PriorityCalculator() {
            @Override
            public void assess(RescueIncident incident) throws InvalidPriorityException {
                threadNames.add(Thread.currentThread().getName());
                super.assess(incident);
            }
        };
        List<RescueIncident> incidents = new ArrayList<>();
        for (int i = 1; i <= 40; i++) {
            incidents.add(TestData.trappedSnake(String.format("INC-%04d", i)));
        }

        try (ConcurrentTaskRunner custom = new ConcurrentTaskRunner(manager, recording, matcher, 4)) {
            BatchResult<RescueIncident> result = custom.assessPriorities(incidents);

            assertEquals(40, result.getSuccessCount());
            assertTrue(incidents.stream().allMatch(i -> i.getPriorityScore() == 65));
        }
        assertFalse(threadNames.isEmpty());
        assertFalse(threadNames.contains(Thread.currentThread().getName()));
        assertTrue(threadNames.stream().allMatch(n -> n.startsWith("rescue-worker-")), threadNames.toString());
    }

    @Test
    @DisplayName("One failing priority task does not stop the others")
    void priorityFailureIsolated() throws Exception {
        PriorityCalculator flaky = new PriorityCalculator() {
            @Override
            public void assess(RescueIncident incident) throws InvalidPriorityException {
                if (incident.getIncidentId().equals("INC-0002")) {
                    throw new InvalidPriorityException("cannot score this one");
                }
                if (incident.getIncidentId().equals("INC-0003")) {
                    throw new IllegalStateException("unexpected bug");
                }
                super.assess(incident);
            }
        };
        List<RescueIncident> incidents = List.of(TestData.injuredBird("INC-0001"), TestData.injuredBird("INC-0002"),
                TestData.injuredBird("INC-0003"), TestData.injuredBird("INC-0004"));

        try (ConcurrentTaskRunner custom = new ConcurrentTaskRunner(manager, flaky, matcher, 2)) {
            BatchResult<RescueIncident> result = custom.assessPriorities(incidents);

            assertEquals(2, result.getSuccessCount());
            assertEquals(2, result.getFailureCount());
            assertTrue(result.getFailures().get(0).contains("INC-0002: cannot score this one"));
            assertTrue(result.getFailures().get(1).contains("INC-0003: unexpected error"));
        }
    }

    @Test
    @DisplayName("assessAllPriorities rescores everything stored; nulls are skipped")
    void assessAll() throws Exception {
        manager.addIncident(TestData.injuredBird("INC-0001"));
        manager.addIncident(TestData.displacedMammal("INC-0002"));

        assertEquals(2, runner.assessAllPriorities().getSuccessCount());
        assertEquals(22, manager.getIncident("INC-0002").getPriorityScore());

        List<RescueIncident> withNull = new ArrayList<>();
        withNull.add(null);
        withNull.add(manager.getIncident("INC-0001"));
        assertEquals(1, runner.assessPriorities(withNull).getSuccessCount());
        assertEquals(0, runner.assessPriorities(null).getSuccessCount());
    }

    // ---- Team search ----
    @Test
    @DisplayName("searchTeams returns each incident's suitable teams, in the order given")
    void searchTeams() throws Exception {
        RescueTeam birdTeam = TestData.birdTeam("T01");
        RescueTeam reptileTeam = TestData.reptileTeam("T02");
        manager.addTeam(birdTeam);
        manager.addTeam(reptileTeam);
        RescueIncident snake = TestData.trappedSnake("INC-0001");
        RescueIncident bird = TestData.injuredBird("INC-0002");
        RescueIncident mammalNeedsGloves = TestData.incident("INC-0003", "MAMMAL", 1, false, "DISPLACED",
                "Park", false, TestData.BASE_TIME, "BITE_GLOVES");

        Map<RescueIncident, List<RescueTeam>> results = runner.searchTeams(List.of(snake, bird, mammalNeedsGloves));

        assertEquals(List.of(snake, bird, mammalNeedsGloves), new ArrayList<>(results.keySet()));
        assertEquals(List.of(reptileTeam), results.get(snake));
        assertEquals(List.of(birdTeam), results.get(bird));
        assertTrue(results.get(mammalNeedsGloves).isEmpty());
        assertEquals(0, birdTeam.getCurrentWorkload(), "search must never assign");
    }

    @Test
    @DisplayName("searchTeamsForPendingIncidents only searches unassigned incidents")
    void searchPendingOnly() throws Exception {
        manager.addTeam(TestData.birdTeam("T01"));
        RescueIncident pending = TestData.injuredBird("INC-0001");
        RescueIncident assigned = TestData.injuredBird("INC-0002");
        assigned.assignTeam("T01");
        manager.addIncident(pending);
        manager.addIncident(assigned);

        Map<RescueIncident, List<RescueTeam>> results = runner.searchTeamsForPendingIncidents();
        assertEquals(Set.of(pending), new HashSet<>(results.keySet()));
    }

    // ---- Lifecycle ----
    @Test
    @DisplayName("After shutdown no new batch can start; shutdown is safe to repeat")
    void shutdownBehaviour() {
        runner.shutdown();
        assertTrue(runner.isShutdown());
        assertDoesNotThrow(runner::shutdown);
        assertThrows(RescueSystemException.class,
                () -> runner.processIncomingReports(validReportFile(1), "x"));
        assertThrows(RescueSystemException.class, () -> runner.assessPriorities(List.of()));
        assertThrows(RescueSystemException.class, () -> runner.searchTeams(List.of()));
    }

    @Test
    @DisplayName("Constructor validates collaborators and thread count")
    void constructorValidation() {
        assertThrows(IllegalArgumentException.class, () -> new ConcurrentTaskRunner(null, calculator, matcher));
        assertThrows(IllegalArgumentException.class, () -> new ConcurrentTaskRunner(manager, null, matcher));
        assertThrows(IllegalArgumentException.class, () -> new ConcurrentTaskRunner(manager, calculator, null));
        assertThrows(IllegalArgumentException.class, () -> new ConcurrentTaskRunner(manager, calculator, matcher, 0));

        try (ConcurrentTaskRunner defaults = new ConcurrentTaskRunner(manager, calculator, matcher)) {
            assertEquals(ConcurrentTaskRunner.DEFAULT_THREAD_COUNT, defaults.getThreadCount());
        }
    }

    @Test
    @DisplayName("BatchResult is read-only and summarises itself")
    void batchResult() throws Exception {
        BatchResult<RescueIncident> result = runner.processIncomingReports(validReportFile(3), "x");

        assertThrows(UnsupportedOperationException.class, () -> result.getSucceeded().clear());
        assertThrows(UnsupportedOperationException.class, () -> result.getFailures().add("x"));
        assertTrue(result.getElapsedMillis() >= 0);
        assertTrue(result.toString().startsWith("3 succeeded, 0 failed"));
    }
}
