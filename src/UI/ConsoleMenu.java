package UI;

import Concurrency.ConcurrentTaskRunner;
import Concurrency.ConcurrentTaskRunner.BatchResult;
import Exceptions.InvalidTeamException;
import Exceptions.RescueSystemException;
import Model.*;
import Model.Animal.AnimalFactory;
import Service.RescueCoordinator;
import Util.Constants;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;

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

    // ---- 1. Report Incident ----
    private void reportIncident() throws RescueSystemException, IOException {
        System.out.println("--- Report a new incident ---");

        String animalType = input.readValidated("Animal type " + AnimalFactory.VALID_TYPES + ": ", text -> {
            if (!AnimalFactory.isValidType(text)) {
                throw new RescueSystemException("Unknown animal type '" + text + "'. Valid types: "
                        + String.join(", ", AnimalFactory.VALID_TYPES) + ".");
            }
            return text.trim().toUpperCase();
        });
        int count = input.readInt("Number of animals: ", 1, 1000);
        boolean specialCondition = askSpecialCondition(animalType);

        System.out.println("Condition:");
        String condition = input.readChoice("Choose condition: ", Constants.VALID_CONDITIONS);

        String location = input.readNonBlank("Approximate location: ");
        boolean immediateDanger = input.readYesNo("Is the animal in immediate danger?");

        List<Equipment> requirements = input.readList(
                "Special equipment needed, comma separated (e.g. ladder, animal carrier) or Enter for none: ",
                true, Equipment::new);

        Reporter reporter = readReporter();

        RescueIncident incident = coordinator.reportIncident(animalType, count, specialCondition, condition,
                location, immediateDanger, requirements, reporter);

        System.out.println();
        System.out.println("Incident reported with ID " + incident.getIncidentId());
        System.out.println("Priority: " + coordinator.explainPriority(incident.getIncidentId()));

        if (input.readYesNo("Find a team for this incident now?", true)) {
            assignTeamTo(incident);
        }
    }

    // Each animal type asks its own question; the answer becomes AnimalFactory's specialCondition flag.
    private boolean askSpecialCondition(String animalType) {
        switch (animalType) {
            case "BIRD":
                return input.readYesNo("Is the bird grounded (unable to fly)?", false);
            case "MAMMAL":
                return input.readYesNo("Are there dependent young involved?", false);
            case "REPTILE":
                // Default yes: an unknown snake is treated as venomous, the safe choice.
                return input.readYesNo("Is the reptile venomous, or could it be?", true);
            case "AMPHIBIAN":
                return input.readYesNo("Is it stranded away from water (dehydration risk)?", false);
            default:
                return false;
        }
    }

    // Asks for the reporter's details again until the Reporter constructor accepts them.
    private Reporter readReporter() {
        System.out.println("Reporter contact details:");
        while (true) {
            boolean staff = input.readYesNo("  Is the reporter a staff member?", false);
            String name = input.readNonBlank("  Name: ");
            String contact = input.readNonBlank("  Contact number (e.g. 0771234567): ");
            String email = input.readOptional("  Email (Enter to skip): ", "");
            try {
                return new Reporter(name, contact, email, staff);
            }
            catch (RescueSystemException e) {
                input.printError(e.getMessage() + " Please enter the reporter's details again.");
            }
        }
    }

    // ---- 2-4. View Incidents ----
    private void viewAllIncidents() {
        printIncidentTable("All incidents (highest priority first)", coordinator.getAllIncidents());
    }

    private void viewPendingIncidents() {
        printIncidentTable("Pending incidents (Critical first)", coordinator.getPendingIncidents());
    }

    private void viewIncidentDetails() throws RescueSystemException {
        RescueIncident incident = readIncident("Incident ID, e.g. INC-0001 or just 1");
        Reporter reporter = incident.getReporter();

        System.out.println(LINE);
        System.out.println("Incident        : " + incident.getIncidentId());
        System.out.println("Animal          : " + incident.getAnimal());
        System.out.println("Condition       : " + incident.getCondition());
        System.out.println("Location        : " + incident.getLocation());
        System.out.println("Immediate danger: " + (incident.isImmediateDanger() ? "YES" : "no"));
        System.out.println("Equipment needed: " + listOrNone(incident.getSpecialRequirements()));
        System.out.println("Skills needed   : " + String.join(", ", incident.getRequiredSkills()));
        System.out.println("Reporter        : " + reporter.getContactDetails() + " (" + reporter.getRole() + ")");
        System.out.println("Reported at     : " + incident.getReportedAt().withNano(0));
        System.out.println("Status          : " + incident.getStatus()
                + (incident.getAssignedTeamId() == null ? "" : " - team " + incident.getAssignedTeamId())
        );
        System.out.println("Priority        : " + coordinator.explainPriority(incident.getIncidentId()));
        System.out.println(LINE);
    }

    private void printIncidentTable(String title, List<RescueIncident> incidents) {
        System.out.println("--- " + title + " (" + incidents.size() + ") ---");
        if (incidents.isEmpty()) {
            System.out.println("No incidents to show.");
            return;
        }
        System.out.printf(INCIDENT_ROW, "ID", "PRIORITY", "ANIMAL", "CONDITION", "DGR",
                "LOCATION", "STATUS", "TEAM");
        for (RescueIncident incident : incidents) {
            String priority = incident.isPriorityAssessed()
                    ? incident.getPriorityLevel() + " " + incident.getPriorityScore()
                    : "NOT ASSESSED";
            System.out.printf(INCIDENT_ROW,
                    incident.getIncidentId(),
                    priority,
                    shorten(incident.getAnimal().toString(), 22),
                    incident.getCondition(),
                    incident.isImmediateDanger() ? "Y" : "N",
                    shorten(incident.getLocation(), 26),
                    incident.getStatus(),
                    incident.getAssignedTeamId() == null ? "-" : incident.getAssignedTeamId()
            );
        }
    }

    // ---- 5-6. Teams ----
    private void viewTeams() {
        List<RescueTeam> teams = coordinator.getAllTeams();
        System.out.println("--- Rescue teams (" + teams.size() + ") ---");
        if (teams.isEmpty()) {
            System.out.println("No teams registered yet. Use option 6 to add one.");
            return;
        }
        System.out.printf(TEAM_ROW, "TEAM", "STATUS", "LOAD", "ANIMALS", "CONTACT");
        for (RescueTeam team : teams) {
            System.out.printf(TEAM_ROW,
                    team.getTeamId(),
                    team.getStatus(),
                    team.getCurrentWorkload() + "/" + team.getMaxSimultaneous(),
                    String.join(",", team.getAnimalCategories()),
                    team.getContactDetails());
            System.out.println("         skills   : " + String.join(", ", team.getSkills()));
            System.out.println("         equipment: " + listOrNone(team.getEquipment())
                    + (team.getBaseLocation().isEmpty() ? "" : " | base: " + team.getBaseLocation())
            );
        }
    }

    private void registerTeam() throws RescueSystemException, IOException {
        System.out.println("--- Register a rescue team ---");

        String teamId = input.readValidated("Team ID (e.g. T05): ", text -> {
            if (text.isBlank()) {
                throw new InvalidTeamException("Team ID cannot be blank.");
            }
            if (coordinator.getIncidentManager().containsTeam(text)) {
                throw new InvalidTeamException("Team " + text.trim().toUpperCase() + " already exists.");
            }
            return text.trim().toUpperCase();
        });

        int memberCount = input.readInt("How many members? ", 1, 20);
        List<TeamMember> members = new ArrayList<>();
        Set<String> memberIds = new LinkedHashSet<>();
        for (int i = 1; i <= memberCount; i++) {
            System.out.println("Member " + i + (i == 1 ? " (team lead, used as the team's contact)" : "") + ":");
            TeamMember member = readTeamMember(memberIds);
            members.add(member);
            memberIds.add(member.getMemberId());
        }

        List<String> categories = input.readList("Animal categories handled " + AnimalFactory.VALID_TYPES
                + ", comma separated: ", false, text -> {
            if (!AnimalFactory.isValidType(text)) {
                throw new InvalidTeamException("Unknown animal category '" + text + "'.");
            }
            return text.trim().toUpperCase();
        });

        System.out.println("Known skills: " + String.join(", ", knownSkills()));
        List<String> skills = input.readList("Rescue skills, comma separated: ", false,
                text -> text.trim().toUpperCase().replaceAll("[\\s-]+", "_"));

        List<Equipment> equipment = input.readList(
                "Equipment, comma separated (e.g. ladder, net, animal carrier) or Enter for none: ",
                true, Equipment::new);

        int maxSimultaneous = input.readInt("Maximum simultaneous incidents: ", 1, 20);
        String baseLocation = input.readOptional("Base location, e.g. Colombo 07 (Enter to skip): ", "");

        // The constructor runs the final checks (InvalidTeamException is caught by handleOption).
        RescueTeam team = new RescueTeam(teamId, members, categories, skills, equipment,
                maxSimultaneous, Constants.AVAILABLE, 0, baseLocation);
        coordinator.registerTeam(team);
        System.out.println("Team registered: " + team);
    }

    private TeamMember readTeamMember(Set<String> usedIds) {
        while (true) {
            String memberId = input.readNonBlank("  Member ID (e.g. M01): ");
            if (usedIds.contains(memberId.trim().toUpperCase())) {
                input.printError("Member ID " + memberId.trim().toUpperCase() + " is already in this team.");
                continue;
            }
            String name = input.readNonBlank("  Name: ");
            String contact = input.readNonBlank("  Contact number: ");
            String specialisation = input.readOptional("  Specialisation (e.g. vet nurse, climber) or Enter for "
                    + TeamMember.DEFAULT_SPECIALISATION + ": ", "");
            try {
                return new TeamMember(memberId, name, contact, specialisation);
            }
            catch (RescueSystemException e) {
                input.printError(e.getMessage() + " Please enter this member again.");
            }
        }
    }

    // Asks each animal type for its skills and adds the condition-based ones.
    private static List<String> knownSkills() {
        Set<String> skills = new LinkedHashSet<>();
        for (String type : AnimalFactory.VALID_TYPES) {
            try {
                skills.addAll(AnimalFactory.create(type, 1, true).getRequiredSkills());
            }
            catch (RescueSystemException e) {
                // cannot happen for the factory's own valid types
            }
        }
        skills.add(RescueIncident.EXTRACTION_SKILL);
        skills.add(RescueIncident.FIRST_AID_SKILL);
        return new ArrayList<>(skills);
    }

    // ---- 7. Find & Assign Team ----
    private void findAndAssignTeam() throws RescueSystemException, IOException {
        List<RescueIncident> pending = coordinator.getPendingIncidents();
        if (pending.isEmpty()) {
            System.out.println("There are no pending incidents waiting for a team.");
            return;
        }
        printIncidentTable("Pending incidents", pending);
        RescueIncident incident = readIncident("Incident ID to assign");
        assignTeamTo(incident);
    }

    /**
     * Shows the suitable teams and lets the coordinator pick one.
     * A team ID that is not in the list can also be typed, which lets the coordinator see exactly why it can't be used.
     */
    private void assignTeamTo(RescueIncident incident) throws RescueSystemException, IOException {
        if (!incident.isPending()) {
            System.out.println(incident.getIncidentId() + " is already " + incident.getStatus()
                    + " and cannot be assigned again.");
            return;
        }

        List<RescueTeam> suitable = coordinator.suggestTeams(incident.getIncidentId());
        if (suitable.isEmpty()) {
            System.out.println(coordinator.explainNoMatch(incident.getIncidentId()));
            System.out.println(incident.getIncidentId() + " stays " + incident.getStatus() + ".");
            return;
        }

        System.out.println("Suitable teams for " + incident.getIncidentId() + " (best first):");
        for (int i = 0; i < suitable.size(); i++) {
            RescueTeam team = suitable.get(i);
            System.out.println("  " + (i + 1) + ". " + team.getTeamId() + " - workload "
                    + team.getCurrentWorkload() + "/" + team.getMaxSimultaneous()
                    + (team.getBaseLocation().isEmpty() ? "" : ", base " + team.getBaseLocation())
                    + ", " + team.getContactDetails()
            );
        }

        String answer = input.readNonBlank("Choose 1-" + suitable.size()
                + ", type another team ID, or 0 to leave it unassigned: "
        );
        if (answer.equals("0")) {
            System.out.println(incident.getIncidentId() + " left as " + incident.getStatus() + ".");
            return;
        }

        String teamId = answer;
        try {
            int number = Integer.parseInt(answer);
            if (number >= 1 && number <= suitable.size()) {
                teamId = suitable.get(number - 1).getTeamId();
            }
        }
        catch (NumberFormatException e) {
            // not a list number, so treat it as a team ID
        }

        coordinator.assignTeam(incident.getIncidentId(), teamId);
        System.out.println("Team " + teamId.toUpperCase() + " assigned to " + incident.getIncidentId() + ".");
    }

    // ---- 8-9. Status Updates ----
    private void updateIncidentStatus() throws RescueSystemException, IOException {
        RescueIncident incident = readIncident("Incident ID");
        System.out.println(incident);
        System.out.println("New status (PENDING_ASSIGNMENT = the team has withdrawn):");
        String status = input.readChoice("Choose status: ", STATUS_CHOICES);
        coordinator.updateStatus(incident.getIncidentId(), status);
        System.out.println(incident.getIncidentId() + " is now " + incident.getStatus() + ".");
    }

    private void updateTeamStatus() throws RescueSystemException, IOException {
        viewTeams();
        if (coordinator.getAllTeams().isEmpty()) {
            return;
        }
        RescueTeam team = readTeam("Team ID");
        System.out.println("New status for " + team.getTeamId() + ":");
        String status = input.readChoice("Choose status: ", TEAM_STATUS_CHOICES);
        coordinator.updateTeamStatus(team.getTeamId(), status);
        System.out.println("Team " + team.getTeamId() + " is now " + team.getStatus() + ".");
    }

    // ---- 10-12. Concurrent Jobs ----
    private void processBatchReports() throws RescueSystemException, IOException {
        String pathText = input.readOptional("Reports file [" + DEFAULT_INCOMING_REPORTS + "]: ",
                DEFAULT_INCOMING_REPORTS.toString());
        Path file = Paths.get(pathText);
        if (!Files.isRegularFile(file)) {
            throw new RescueSystemException("File not found: " + file.toAbsolutePath());
        }

        BatchResult<RescueIncident> result = taskRunner.processIncomingReports(file);
        printFailures(result);
        if (result.getSuccessCount() > 0) {
            coordinator.saveAll(); // the worker threads don't save; save once for the whole batch
            System.out.println(result.getSuccessCount() + " new incident(s) saved.");
        }
    }

    private void searchTeamsForPending() throws RescueSystemException {
        Map<RescueIncident, List<RescueTeam>> results = taskRunner.searchTeamsForPendingIncidents();
        if (results.isEmpty()) {
            System.out.println("There are no pending incidents.");
            return;
        }
        System.out.println();
        System.out.println("Results (nothing has been assigned; use option 7 to assign):");
        for (Map.Entry<RescueIncident, List<RescueTeam>> entry : results.entrySet()) {
            List<String> ids = new ArrayList<>();
            for (RescueTeam team : entry.getValue()) {
                ids.add(team.getTeamId());
            }
            RescueIncident incident = entry.getKey();
            System.out.println("  " + incident.getIncidentId() + " [" + incident.getPriorityLevel() + "] -> "
                    + (ids.isEmpty() ? "no suitable team" : String.join(", ", ids)));
        }
    }

    private void recalculatePriorities() throws RescueSystemException, IOException {
        BatchResult<RescueIncident> result = taskRunner.assessAllPriorities();
        printFailures(result);
        coordinator.saveAll();
    }

    private void printFailures(BatchResult<?> result) {
        for (String failure : result.getFailures()) {
            input.printError(failure);
        }
    }

    // ---- 13. Report ----
    private void generateReport() throws IOException {
        Path report = Paths.get(coordinator.generateReport());
        System.out.println(new String(Files.readAllBytes(report), StandardCharsets.UTF_8));
        System.out.println("Report saved to " + report.toAbsolutePath());
    }

    // ---- 0. Exit ----
    // Returns true if it is OK to exit.
    private boolean saveAndExit() {
        try {
            coordinator.saveAll();
            System.out.println("All data saved. Goodbye!");
            return true;
        }
        catch (IOException e) {
            System.out.println("FILE ERROR: could not save (" + e.getMessage() + ").");
            return input.readYesNo("Exit anyway and lose unsaved changes?", false);
        }
    }

    private void saveQuietly() {
        try {
            coordinator.saveAll();
            System.out.println("All data saved.");
        }
        catch (IOException e) {
            System.out.println("FILE ERROR: could not save (" + e.getMessage() + ").");
        }
    }

    // ---- Helpers ----
    // Accepts "INC-0001", "inc-1" or just "1", and re-prompts until the incident exists. Enter cancels.
    private RescueIncident readIncident(String label) throws RescueSystemException {
        if (coordinator.getAllIncidents().isEmpty()) {
            throw new RescueSystemException("There are no incidents yet.");
        }
        while (true) {
            String text = input.readLine(label + " (Enter to cancel): ");
            if (text.isEmpty()) {
                throw new CancelledException();
            }
            try {
                return coordinator.getIncident(toIncidentId(text));
            }
            catch (RescueSystemException e) {
                input.printError(e.getMessage());
            }
        }
    }

    // Re-prompts until the team exists. Enter cancels.
    private RescueTeam readTeam(String label) throws RescueSystemException {
        while (true) {
            String text = input.readLine(label + " (Enter to cancel): ");
            if (text.isEmpty()) {
                throw new CancelledException();
            }
            try {
                return coordinator.getIncidentManager().getTeam(text);
            }
            catch (RescueSystemException e) {
                input.printError(e.getMessage());
            }
        }
    }

    private static String toIncidentId(String text) {
        String cleaned = text.trim().toUpperCase();
        String digits = cleaned.startsWith("INC-") ? cleaned.substring(4) : cleaned;
        if (!digits.isEmpty() && digits.chars().allMatch(Character::isDigit) && digits.length() <= 9) {
            return String.format("INC-%04d", Integer.parseInt(digits));
        }
        return cleaned;
    }

    private static String listOrNone(List<?> items) {
        if (items.isEmpty()) {
            return "none";
        }
        List<String> names = new ArrayList<>();
        for (Object item : items) {
            names.add(item.toString());
        }
        return String.join(", ", names);
    }

    private static String shorten(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 3) + "...";
    }
}