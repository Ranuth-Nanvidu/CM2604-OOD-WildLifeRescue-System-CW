import Exceptions.RescueSystemException;
import IO.FileManager;
import Model.Equipment;
import Model.Reporter;
import Model.RescueIncident;
import Model.RescueTeam;
import Service.IncidentManager;
import Service.PriorityCalculator;
import Service.RescueCoordinator;
import Service.TeamMatcher;

import java.io.IOException;
import java.nio.file.Paths;
import java.util.List;

public class Main {
    public static void main(String[] args) {
        try {
            FileManager fileManager = new FileManager();
            IncidentManager incidentManager = new IncidentManager();

            System.out.println("=== Loading teams.csv ===");
            List<RescueTeam> teams = fileManager.loadTeams();
            for (String warning : fileManager.getLastLoadWarnings()) {
                System.out.println("Skipped: " + warning);
            }
            for (RescueTeam team : teams) {
                incidentManager.addTeam(team);
                System.out.println(team);
            }

            System.out.println("\n=== Loading incidents.csv ===");
            List<RescueIncident> incidents = fileManager.loadIncidents();
            for (String warning : fileManager.getLastLoadWarnings()) {
                System.out.println("Skipped: " + warning);
            }
            for (RescueIncident incident : incidents) {
                incidentManager.addIncident(incident);
                System.out.println(incident);
            }

            System.out.println("\n=== Loading incidents_invalid.csv ===");
            List<RescueIncident> goodRows =
                    fileManager.loadIncidents(Paths.get("Data", "Test", "incidents_invalid.csv"));
            System.out.println("Good rows loaded: " + goodRows.size());
            for (String warning : fileManager.getLastLoadWarnings()) {
                System.out.println("Skipped: " + warning);
            }

            System.out.println("\n=== Reporting a new incident ===");
            RescueCoordinator coordinator = new RescueCoordinator(incidentManager, new TeamMatcher(),
                    new PriorityCalculator(), fileManager);

            Reporter reporter = new Reporter("Ishara Gunawardena", "0778899001", "ishara@mail.com", false);
            RescueIncident newIncident = coordinator.reportIncident("MAMMAL", 2, true, "INJURED",
                    "Baseline Road, Dehiwala", true, List.of(new Equipment("ANIMAL_CARRIER")), reporter);
            System.out.println("Saved: " + newIncident);

            RescueTeam team = coordinator.autoAssign(newIncident.getIncidentId());
            if (team == null) {
                System.out.println(coordinator.explainNoMatch(newIncident.getIncidentId()));
            }
            else {
                System.out.println("Assigned to " + team.getTeamId() + " and saved");
            }

            System.out.println("\n=== Generating report ===");
            String reportPath = coordinator.generateReport();
            System.out.println("Report saved to " + reportPath);

        }
        catch (IOException e) {
            System.out.println("File error: " + e.getMessage());
        }
        catch (RescueSystemException e) {
            System.out.println("Error: " + e.getMessage());
        }
    }
}