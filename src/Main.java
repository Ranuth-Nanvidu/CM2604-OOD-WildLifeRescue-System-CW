import Concurrency.ConcurrentTaskRunner;
import Exceptions.RescueSystemException;
import IO.FileManager;
import Model.RescueIncident;
import Model.RescueTeam;
import Service.IncidentManager;
import Service.PriorityCalculator;
import Service.RescueCoordinator;
import Service.TeamMatcher;
import UI.ConsoleMenu;
import UI.InputHelper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Scanner;

/**
 * Entry point. Builds the objects, loads the CSV files, starts the menu and shuts down cleanly.
 *
 * Main is the only place that creates the collaborators; they are passed into
 * RescueCoordinator and ConsoleMenu, so each class can be tested on its own.
 *
 * Run from the project folder, so Data/ and Reports/ are found next to src/.
 */

public class Main {
    public static void main(String[] args) {
        // ---- Build the system ----
        FileManager fileManager;
        try {
            fileManager = new FileManager();          // Data/teams.csv, Data/incidents.csv, Reports/
        }
        catch (IOException e) {
            System.out.println("Cannot create the data folders: " + e.getMessage());
            return;
        }
        IncidentManager incidentManager = new IncidentManager();
        PriorityCalculator priorityCalculator = new PriorityCalculator();
        TeamMatcher teamMatcher = new TeamMatcher();
        RescueCoordinator coordinator =
                new RescueCoordinator(incidentManager, teamMatcher, priorityCalculator, fileManager);

        // ---- Load saved data (teams first, because incidents refer to team IDs) ----
        System.out.println("Loading data...");
        loadTeams(fileManager, incidentManager);
        loadIncidents(fileManager, incidentManager);
        checkAssignedTeamsExist(incidentManager);

        // try-with-resources: the thread pool is shut down however the program ends.
        try (ConcurrentTaskRunner taskRunner =
                     new ConcurrentTaskRunner(incidentManager, priorityCalculator, teamMatcher)) {

            // Recalculate every loaded incident's priority in parallel.
            if (incidentManager.getIncidentCount() > 0) {
                ConcurrentTaskRunner.BatchResult<RescueIncident> result = taskRunner.assessAllPriorities();
                for (String failure : result.getFailures()) {
                    System.out.println("  ! " + failure);
                }
            }

            Scanner scanner = new Scanner(System.in);
            ConsoleMenu menu = new ConsoleMenu(coordinator, taskRunner, new InputHelper(scanner));
            menu.run();
        }
        catch (RescueSystemException e) {
            System.out.println("ERROR: " + e.getMessage());
        }
    }

    // ---- Loading ----
    private static void loadTeams(FileManager fileManager, IncidentManager incidentManager) {
        Path file = fileManager.getTeamsFile();
        if (!Files.exists(file)) {
            System.out.println("  No teams file found at " + file + ". Starting with no teams.");
            return;
        }
        try {
            List<RescueTeam> teams = fileManager.loadTeams();
            printWarnings(fileManager.getLastLoadWarnings());
            int added = 0;
            for (RescueTeam team : teams) {
                try {
                    incidentManager.addTeam(team);
                    added++;
                }
                catch (RescueSystemException e) {
                    System.out.println("  ! " + e.getMessage());
                }
            }
            System.out.println("  Loaded " + added + " team(s) from " + file);
        }
        catch (IOException e) {
            System.out.println("  ! Could not read " + file + ": " + e.getMessage() + ". Starting with no teams.");
        }
    }

    private static void loadIncidents(FileManager fileManager, IncidentManager incidentManager) {
        Path file = fileManager.getIncidentsFile();
        if (!Files.exists(file)) {
            System.out.println("  No incidents file found at " + file + ". Starting with no incidents.");
            return;
        }
        try {
            List<RescueIncident> incidents = fileManager.loadIncidents();
            printWarnings(fileManager.getLastLoadWarnings());
            int added = 0;
            for (RescueIncident incident : incidents) {
                try {
                    incidentManager.addIncident(incident);   // DuplicateIncidentException
                    added++;
                }
                catch (RescueSystemException e) {
                    System.out.println("  ! " + e.getMessage());
                }
            }
            System.out.println("  Loaded " + added + " incident(s) from " + file);
        }
        catch (IOException e) {
            System.out.println("  ! Could not read " + file + ": " + e.getMessage()
                    + ". Starting with no incidents."
            );
        }
    }

    // An incident saved as assigned to a team that no longer exists in teams.csv is reported.
    private static void checkAssignedTeamsExist(IncidentManager incidentManager) {
        for (RescueIncident incident : incidentManager.getAllIncidents()) {
            String teamId = incident.getAssignedTeamId();
            if (teamId != null && !incidentManager.containsTeam(teamId)) {
                System.out.println("  ! " + incident.getIncidentId() + " is assigned to team " + teamId
                        + ", which is not in the teams file."
                );
            }
        }
    }

    private static void printWarnings(List<String> warnings) {
        for (String warning : warnings) {
            System.out.println("  ! " + warning);
        }
    }
}