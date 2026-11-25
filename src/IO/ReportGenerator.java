package IO;

import Model.RescueIncident;
import Util.Constants;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Builds the text of the rescue report: completed vs pending incidents.
 *
 * This class only builds a String. FileManager writes it to reports/,
 * so the report layout can be unit-tested without touching any files.
 *
 * "Pending" means every incident that is not COMPLETED yet.
 */
public final class ReportGenerator {
    private static final DateTimeFormatter HEADER_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String NOT_ASSESSED = "NOT ASSESSED";
    private static final String NO_TEAM = "-";
    private static final int WIDTH = 125;
    private static final int LOCATION_WIDTH = 30;
    private static final int ANIMAL_WIDTH = 32;

    private static final String ROW_FORMAT = "%-10s %-32s %-10s %-14s %-19s %-6s %s%n";

    private static final List<String> PENDING_STATUSES = List.of(
            Constants.REPORTED, Constants.PENDING_ASSIGNMENT, Constants.ASSIGNED, Constants.IN_PROGRESS);

    // Utility class
    private ReportGenerator() {
    }

    public static String generate(Collection<RescueIncident> incidents, LocalDateTime generatedAt) {
        Objects.requireNonNull(incidents, "incidents");
        Objects.requireNonNull(generatedAt, "generatedAt");

        List<RescueIncident> completed = new ArrayList<>();
        List<RescueIncident> pending = new ArrayList<>();
        for (RescueIncident incident : incidents) {
            if (incident.isCompleted()) {
                completed.add(incident);
            } else {
                pending.add(incident);
            }
        }
        completed.sort(Comparator.comparing(RescueIncident::getIncidentId));
        Collections.sort(pending);                     // natural order: highest priority first

        StringBuilder report = new StringBuilder();
        appendTitle(report, generatedAt);
        appendSummary(report, incidents.size(), completed.size(), pending);
        appendSection(report, "COMPLETED INCIDENTS (" + completed.size() + ")", completed);
        appendSection(report, "PENDING INCIDENTS (" + pending.size() + "), highest priority first", pending);
        report.append("=".repeat(WIDTH)).append(System.lineSeparator());
        report.append("End of report").append(System.lineSeparator());
        return report.toString();
    }

    // ---- Sections ----
    private static void appendTitle(StringBuilder report, LocalDateTime generatedAt) {
        report.append("=".repeat(WIDTH)).append(System.lineSeparator());
        report.append(" URBAN WILDLIFE RESCUE COORDINATION SYSTEM - RESCUE REPORT").append(System.lineSeparator());
        report.append(" Generated: ").append(generatedAt.format(HEADER_TIME)).append(System.lineSeparator());
        report.append("=".repeat(WIDTH)).append(System.lineSeparator()).append(System.lineSeparator());
    }

    private static void appendSummary(StringBuilder report, int total, int completedCount,
                                      List<RescueIncident> pending) {
        report.append("SUMMARY").append(System.lineSeparator());
        report.append(String.format("  %-28s: %d%n", "Total incidents", total));
        report.append(String.format("  %-28s: %d%n", "Completed", completedCount));
        report.append(String.format("  %-28s: %d%n", "Pending (not completed)", pending.size()));

        // Pending broken down by status
        Map<String, Integer> byStatus = new LinkedHashMap<>();
        for (String status : PENDING_STATUSES) {
            byStatus.put(status, 0);
        }
        for (RescueIncident incident : pending) {
            byStatus.merge(String.valueOf(incident.getStatus()), 1, Integer::sum);
        }
        byStatus.forEach((status, count) ->
                report.append(String.format("    %-26s: %d%n", status, count)));
        report.append(System.lineSeparator());

        // Pending broken down by priority level
        Map<String, Integer> byPriority = new LinkedHashMap<>();
        for (String level : Constants.VALID_PRIORITIES) {
            byPriority.put(level, 0);
        }
        byPriority.put(NOT_ASSESSED, 0);
        for (RescueIncident incident : pending) {
            byPriority.merge(priorityLevelOf(incident), 1, Integer::sum);
        }
        report.append("PENDING BY PRIORITY").append(System.lineSeparator());
        byPriority.forEach((level, count) ->
                report.append(String.format("  %-28s: %d%n", level, count)));
        report.append(System.lineSeparator());
    }

    private static void appendSection(StringBuilder report, String title, List<RescueIncident> incidents) {
        report.append("-".repeat(WIDTH)).append(System.lineSeparator());
        report.append(title).append(System.lineSeparator());
        report.append("-".repeat(WIDTH)).append(System.lineSeparator());

        if (incidents.isEmpty()) {
            report.append("  (none)").append(System.lineSeparator()).append(System.lineSeparator());
            return;
        }
        report.append(String.format(ROW_FORMAT,
                "ID", "Animal", "Condition", "Priority", "Status", "Team", "Location"));
        for (RescueIncident incident : incidents) {
            report.append(String.format(ROW_FORMAT,
                    incident.getIncidentId(),
                    shorten(incident.getAnimal().toString(), ANIMAL_WIDTH),
                    incident.getCondition(),
                    priorityText(incident),
                    incident.getStatus(),
                    incident.getAssignedTeamId() == null ? NO_TEAM : incident.getAssignedTeamId(),
                    shorten(incident.getLocation(), LOCATION_WIDTH)));
        }
        report.append(System.lineSeparator());
    }

    // ---- Helpers ----
    private static String priorityLevelOf(RescueIncident incident) {
        String level = incident.getPriorityLevel();
        if (level == null || level.isBlank()) {
            return NOT_ASSESSED;
        }
        return level;
    }

    private static String priorityText(RescueIncident incident) {
        String level = priorityLevelOf(incident);
        if (NOT_ASSESSED.equals(level)) {
            return level;
        }
        return level + " (" + incident.getPriorityScore() + ")";
    }

    private static String shorten(String text, int maxLength) {
        if (text == null) {
            return "";
        }
        if (text.length() <= maxLength) {
            return text;
        }
        return text.substring(0, maxLength - 3) + "...";
    }
}