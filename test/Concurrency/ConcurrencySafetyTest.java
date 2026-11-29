package Concurrency;

import Exceptions.DuplicateIncidentException;
import Exceptions.RescueSystemException;
import Exceptions.TeamUnavailableException;
import IO.FileManager;
import Model.RescueIncident;
import Model.RescueTeam;
import Service.IncidentManager;
import Service.PriorityCalculator;
import Service.RescueCoordinator;
import Service.TeamMatcher;
import TestSupport.TestData;
import Util.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Thread-safety of shared state under real contention. Every thread waits on a
 * start gate (CountDownLatch) so they all hit the shared object at the same moment.
 */
class ConcurrencySafetyTest {

    private static final int THREADS = 20;

    @TempDir
    Path tempDir;

    private ExecutorService pool;
    private CountDownLatch startGate;

    @BeforeEach
    void setUp() {
        pool = Executors.newFixedThreadPool(THREADS);
        startGate = new CountDownLatch(1);
    }

    @AfterEach
    void tearDown() {
        pool.shutdownNow();
    }

    // Submits every job, opens the gate so they start together, and waits for all to finish.
    private void runTogether(List<Callable<Void>> jobs) throws Exception {
        List<Future<Void>> futures = new ArrayList<>();
        for (Callable<Void> job : jobs) {
            futures.add(pool.submit(() -> {
                startGate.await();
                return job.call();
            }));
        }
        startGate.countDown();
        for (Future<Void> f : futures) {
            f.get(30, TimeUnit.SECONDS);
        }
    }

    @Test
    @DisplayName("20 threads race for a team with 3 slots: exactly 3 win, workload never exceeds max")
    void teamNeverOverAssigned() throws Exception {
        RescueTeam team = TestData.birdTeam("T01", 3, Constants.AVAILABLE, 0, "");
        AtomicInteger accepted = new AtomicInteger();
        AtomicInteger refused = new AtomicInteger();

        List<Callable<Void>> jobs = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            jobs.add(() -> {
                try {
                    team.takeIncident();
                    accepted.incrementAndGet();
                }
                catch (TeamUnavailableException e) {
                    refused.incrementAndGet();
                }
                return null;
            });
        }
        runTogether(jobs);

        assertEquals(3, accepted.get());
        assertEquals(THREADS - 3, refused.get());
        assertEquals(3, team.getCurrentWorkload());
        assertEquals(Constants.TEAM_ASSIGNED, team.getStatus());
    }

    @Test
    @DisplayName("20 coordinators assign different incidents to one 2-slot team: only 2 succeed")
    void coordinatorAssignmentIsSafe() throws Exception {
        IncidentManager manager = new IncidentManager();
        FileManager files = new FileManager(tempDir.resolve("teams.csv"), tempDir.resolve("incidents.csv"),
                tempDir.resolve("reports"));
        RescueCoordinator coordinator = new RescueCoordinator(manager, new TeamMatcher(),
                new PriorityCalculator(), files);
        RescueTeam team = TestData.birdTeam("T01"); // max 2
        manager.addTeam(team);
        for (int i = 1; i <= THREADS; i++) {
            manager.addIncident(TestData.injuredBird(String.format("INC-%04d", i)));
        }

        AtomicInteger assigned = new AtomicInteger();
        AtomicInteger refused = new AtomicInteger();
        List<Callable<Void>> jobs = new ArrayList<>();
        for (int i = 1; i <= THREADS; i++) {
            String incidentId = String.format("INC-%04d", i);
            jobs.add(() -> {
                try {
                    coordinator.assignTeam(incidentId, "T01");
                    assigned.incrementAndGet();
                }
                catch (TeamUnavailableException e) {
                    refused.incrementAndGet();
                }
                return null;
            });
        }
        runTogether(jobs);

        assertEquals(2, assigned.get());
        assertEquals(THREADS - 2, refused.get());
        assertEquals(2, team.getCurrentWorkload());
        assertEquals(2, manager.getIncidentsForTeam("T01").size());
        assertEquals(THREADS - 2, manager.getPendingIncidents().size());
    }

    @Test
    @DisplayName("20 threads add the same incident ID: exactly one is stored")
    void duplicateCheckIsAtomic() throws Exception {
        IncidentManager manager = new IncidentManager();
        AtomicInteger added = new AtomicInteger();
        AtomicInteger duplicates = new AtomicInteger();

        List<Callable<Void>> jobs = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            jobs.add(() -> {
                try {
                    manager.addIncident(TestData.injuredBird("INC-0001"));
                    added.incrementAndGet();
                }
                catch (DuplicateIncidentException e) {
                    duplicates.incrementAndGet();
                }
                return null;
            });
        }
        runTogether(jobs);

        assertEquals(1, added.get());
        assertEquals(THREADS - 1, duplicates.get());
        assertEquals(1, manager.getIncidentCount());
    }

    @Test
    @DisplayName("200 incidents created from 20 threads all get unique IDs")
    void concurrentCreateGivesUniqueIds() throws Exception {
        IncidentManager manager = new IncidentManager();
        FileManager files = new FileManager(tempDir.resolve("teams.csv"), tempDir.resolve("incidents.csv"),
                tempDir.resolve("reports"));
        RescueCoordinator coordinator = new RescueCoordinator(manager, new TeamMatcher(),
                new PriorityCalculator(), files);
        Set<String> ids = ConcurrentHashMap.newKeySet();

        List<Callable<Void>> jobs = new ArrayList<>();
        for (int t = 0; t < THREADS; t++) {
            jobs.add(() -> {
                for (int i = 0; i < 10; i++) {
                    RescueIncident incident = coordinator.createIncident("MAMMAL", 1, false, "DISPLACED",
                            "Park", false, List.of(), TestData.reporter());
                    ids.add(incident.getIncidentId());
                }
                return null;
            });
        }
        runTogether(jobs);

        assertEquals(200, ids.size());
        assertEquals(200, manager.getIncidentCount());
    }

    @Test
    @DisplayName("Concurrent take/release keeps workload within 0..max")
    void takeAndReleaseStayInBounds() throws Exception {
        RescueTeam team = TestData.birdTeam("T01", 2, Constants.AVAILABLE, 0, "");
        AtomicInteger outOfBounds = new AtomicInteger();

        List<Callable<Void>> jobs = new ArrayList<>();
        for (int t = 0; t < THREADS; t++) {
            jobs.add(() -> {
                for (int i = 0; i < 200; i++) {
                    try {
                        team.takeIncident();
                        int w = team.getCurrentWorkload();
                        if (w < 0 || w > team.getMaxSimultaneous()) {
                            outOfBounds.incrementAndGet();
                        }
                        team.releaseIncident();
                    }
                    catch (TeamUnavailableException e) {
                        // team full right now; try again
                    }
                }
                return null;
            });
        }
        runTogether(jobs);

        assertEquals(0, outOfBounds.get());
        assertEquals(0, team.getCurrentWorkload());
        assertEquals(Constants.AVAILABLE, team.getStatus());
    }

    @Test
    @DisplayName("Concurrent status updates on one incident: only one completion releases the team")
    void doubleCompletionReleasesOnce() throws Exception {
        IncidentManager manager = new IncidentManager();
        FileManager files = new FileManager(tempDir.resolve("teams.csv"), tempDir.resolve("incidents.csv"),
                tempDir.resolve("reports"));
        RescueCoordinator coordinator = new RescueCoordinator(manager, new TeamMatcher(),
                new PriorityCalculator(), files);
        RescueTeam team = TestData.birdTeam("T01", 3, Constants.AVAILABLE, 0, "");
        manager.addTeam(team);
        manager.addIncident(TestData.injuredBird("INC-0001"));
        manager.addIncident(TestData.injuredBird("INC-0002"));
        coordinator.assignTeam("INC-0001", "T01");
        coordinator.assignTeam("INC-0002", "T01");

        AtomicInteger completed = new AtomicInteger();
        List<Callable<Void>> jobs = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            jobs.add(() -> {
                try {
                    coordinator.updateStatus("INC-0001", Constants.COMPLETED);
                    completed.incrementAndGet();
                }
                catch (RescueSystemException e) {
                    // already completed by another thread
                }
                return null;
            });
        }
        runTogether(jobs);

        assertEquals(1, completed.get());
        assertEquals(1, team.getCurrentWorkload(), "INC-0002 still holds one slot");
    }
}
