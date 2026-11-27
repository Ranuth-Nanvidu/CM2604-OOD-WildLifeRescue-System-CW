package UI;

import Concurrency.ConcurrentTaskRunner;
import Exceptions.RescueSystemException;
import Service.RescueCoordinator;
import Util.Constants;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/**
 * The console user interface: shows the menu, collects input and calls RescueCoordinator.
 *
 * It holds no rescue logic of its own. Every action is forwarded to the coordinator
 * (or to the ConcurrentTaskRunner for the batch jobs), and every system error is caught
 * in ONE place, handleOption(), by catching the base RescueSystemException:
 * the message is shown and the user goes back to the menu.
 */
public class ConsoleMenu {
    public static final Path DEFAULT_INCOMING_REPORTS = Paths.get("Data", "incoming_reports.csv");

    // Startup ASCII Art.
    private static final String[] BANNER = {
            "=============================================================================================",
            "  __        _____ _     ____  _     ___ _____ _____    ____  _____ ____   ____ _   _ _____",
            "  \\ \\      / /_ _| |   |  _ \\| |   |_ _|  ___| ____|  |  _ \\| ____/ ___| / ___| | | | ____|",
            "   \\ \\ /\\ / / | || |   | | | | |    | || |_  |  _|    | |_) |  _| \\___ \\| |   | | | |  _|",
            "    \\ V  V /  | || |___| |_| | |___ | ||  _| | |___   |  _ <| |___ ___) | |___| |_| | |___",
            "     \\_/\\_/  |___|_____|____/|_____|___|_|   |_____|  |_| \\_\\_____|____/ \\____|\\___/|_____|",
            "",
            "      U R B A N   W I L D L I F E   R E S C U E   C O O R D I N A T I O N   S Y S T E M",
            "============================================================================================="
    };

    private static final String LINE = "-".repeat(110);
    private static final String INCIDENT_ROW = "%-9s %-13s %-22s %-10s %-3s %-26s %-18s %s%n";
    private static final String TEAM_ROW = "%-8s %-12s %-5s %-28s %s%n";

    // Statuses the coordinator can move to through "Update incident status".
    // ASSIGNED is left out on purpose: that happens through "Find & assign team".
    private static final List<String> STATUS_CHOICES =
            List.of(Constants.IN_PROGRESS, Constants.COMPLETED, Constants.PENDING_ASSIGNMENT);

    private static final List<String> TEAM_STATUS_CHOICES = List.of(Constants.AVAILABLE, Constants.UNAVAILABLE);

    // Thrown when the user presses Enter at an ID prompt to go back to the menu.
    private static class CancelledException extends RescueSystemException {
        private static final long serialVersionUID = 1L;

        CancelledException() {
            super("Cancelled.");
        }
    }

    private final RescueCoordinator coordinator;
    private final ConcurrentTaskRunner taskRunner;
    private final InputHelper input;

    public ConsoleMenu(RescueCoordinator coordinator, ConcurrentTaskRunner taskRunner, InputHelper input) {
        if (coordinator == null || taskRunner == null || input == null) {
            throw new IllegalArgumentException("ConsoleMenu needs a coordinator, a task runner and an input helper.");
        }
        this.coordinator = coordinator;
        this.taskRunner = taskRunner;
        this.input = input;
    }

    // ---- Menu Loop ----
    // Runs until the user chooses Save & exit (or the input ends).
    public void run() {
        printBanner();
        boolean running = true;
        try {
            while (running) {
                printMenu();
                int choice = input.readInt("Choose an option: ", 0, 13);
                System.out.println();
                running = handleOption(choice);
            }
        }
        catch (InputHelper.InputClosedException e) {
            System.out.println();
            System.out.println("Input ended. Saving before closing...");
            saveQuietly();
        }
    }

    private void printBanner() {
        System.out.println();
        for (String line : BANNER) {
            System.out.println(line);
        }
        System.out.println("  " + coordinator.getAllIncidents().size() + " incident(s), "
                + coordinator.getPendingIncidents().size() + " pending, "
                + coordinator.getAllTeams().size() + " team(s) loaded.");
    }

    private void printMenu() {
        System.out.println();
        System.out.println(LINE);
        System.out.println(" 1. Report incident                      8. Update incident status");
        System.out.println(" 2. View all incidents                   9. Update team status");
        System.out.println(" 3. View incident details               10. Process batch reports (concurrent)");
        System.out.println(" 4. View pending (by priority)          11. Search teams for all pending (concurrent)");
        System.out.println(" 5. View rescue teams                   12. Recalculate all priorities (concurrent)");
        System.out.println(" 6. Register rescue team                13. Generate rescue report");
        System.out.println(" 7. Find & assign team                   0. Save & exit");
        System.out.println(LINE);
    }

    // Runs one menu option. Every option is protected by the same try/catch, so an error in any of them is reported and the menu carries on.
    private boolean handleOption(int choice) {
        try {
            switch (choice) {
                case 1:  reportIncident();          break;
                case 2:  viewAllIncidents();        break;
                case 3:  viewIncidentDetails();     break;
                case 4:  viewPendingIncidents();    break;
                case 5:  viewTeams();               break;
                case 6:  registerTeam();            break;
                case 7:  findAndAssignTeam();       break;
                case 8:  updateIncidentStatus();    break;
                case 9:  updateTeamStatus();        break;
                case 10: processBatchReports();     break;
                case 11: searchTeamsForPending();   break;
                case 12: recalculatePriorities();   break;
                case 13: generateReport();          break;
                case 0:  return !saveAndExit();
                default: input.printError("Unknown option.");
            }
        }
        catch (CancelledException e) {
            System.out.println("Cancelled.");
        }
        catch (RescueSystemException e) {
            // One catch for every custom exception.
            System.out.println("ERROR: " + e.getMessage());
        }
        catch (IOException e) {
            System.out.println("FILE ERROR: " + e.getMessage());
            System.out.println("Your change is kept in memory and will be saved again on exit.");
        }
        return true;
    }
}
