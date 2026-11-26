package Concurrency;

import Exceptions.InvalidPriorityException;
import Exceptions.MissingLocationException;
import Exceptions.RescueSystemException;
import IO.CsvParser;
import Model.Animal.AnimalFactory;
import Model.Equipment;
import Model.RescueIncident;
import Model.Reporter;
import Service.IncidentManager;
import Service.PriorityCalculator;
import Util.Constants;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

/**
 * Turns one line of incoming_reports.csv into a stored, prioritised RescueIncident.
 *
 * Each ReportProcessor handles exactly one report, so many of them can run at the same time
 * on the ConcurrentTaskRunner's thread pool. It implements Callable because
 * it returns the new incident and may throw a checked exception. Both come back to the
 * caller through the Future.
 *
 * Steps: parse -> validate -> generate ID -> create incident -> assess priority -> store.
 */
public class ReportProcessor implements Callable<RescueIncident> {
    // incoming_reports.csv has no ID or saved state: those are created by the system.
    public static final String INCOMING_HEADER =
            "animalType,count,specialCondition,condition,location,immediateDanger,"
                    + "specialRequirements,reporterName,reporterContact,reporterEmail,reporterIsStaff";

    private static final int INCOMING_COLUMNS = 11;
    private static final String LIST_SEPARATOR = ";";

    private final String line;
    private final int lineNumber;
    private final String sourceName;
    private final IncidentManager incidentManager;
    private final PriorityCalculator priorityCalculator;

    public ReportProcessor(String line, int lineNumber, String sourceName,
                           IncidentManager incidentManager, PriorityCalculator priorityCalculator) {
        if (incidentManager == null || priorityCalculator == null) {
            throw new IllegalArgumentException("IncidentManager and PriorityCalculator are required");
        }
        this.line = line;
        this.lineNumber = lineNumber;
        this.sourceName = sourceName == null ? "incoming reports" : sourceName;
        this.incidentManager = incidentManager;
        this.priorityCalculator = priorityCalculator;
    }

    @Override
    public RescueIncident call() throws RescueSystemException {
        String thread = Thread.currentThread().getName();
        try {
            List<String> fields = parseFields();

            String animalType = fields.get(0);
            int count = parseCount(fields.get(1));
            boolean specialCondition = parseBoolean(fields.get(2), "specialCondition");
            String condition = fields.get(3);
            String location = fields.get(4);
            boolean immediateDanger = parseBoolean(fields.get(5), "immediateDanger");
            List<Equipment> requirements = parseEquipment(fields.get(6));
            Reporter reporter = new Reporter(fields.get(7), fields.get(8),
                    blankToNull(fields.get(9)), parseBoolean(fields.get(10), "reporterIsStaff"));

            // Check everything before taking an ID, so a bad report doesn't leave a gap in the sequence.
            validateBeforeId(animalType, count, specialCondition, condition, location);

            // AtomicInteger inside IdGenerator: two threads can never get the same ID.
            String id = incidentManager.generateIncidentId();
            RescueIncident incident = new RescueIncident(id, animalType, count, specialCondition,
                    condition, location, immediateDanger, requirements, reporter);

            priorityCalculator.assess(incident);   // RescueIncident.setPriority() is synchronized
            incidentManager.addIncident(incident); // ConcurrentHashMap.putIfAbsent: atomic duplicate check

            System.out.println("[" + thread + "] " + sourceName + " line " + lineNumber + " -> "
                    + incident.getIncidentId() + " " + incident.getPriorityLevel()
                    + " (" + incident.getPriorityScore() + ")");
            return incident;

        }
        catch (RescueSystemException e) {
            throw new RescueSystemException(prefix() + e.getMessage(), e);
        }
        catch (IllegalArgumentException e) {
            // Thrown by CsvParser.splitLine() and the parse helpers below.
            throw new RescueSystemException(prefix() + e.getMessage(), e);
        }
    }

    public int getLineNumber() {
        return lineNumber;
    }

    public String getLine() {
        return line;
    }

    // ---- Parsing ----
    private List<String> parseFields() throws RescueSystemException {
        if (line == null || line.isBlank()) {
            throw new RescueSystemException("the report line is empty");
        }
        List<String> fields = CsvParser.splitLine(line); // handles quoted locations with commas
        if (fields.size() != INCOMING_COLUMNS) {
            throw new RescueSystemException("expected " + INCOMING_COLUMNS
                    + " columns but found " + fields.size());
        }
        return fields;
    }

    private static int parseCount(String value) {
        try {
            return Integer.parseInt(value.trim());
        }
        catch (NumberFormatException e) {
            throw new IllegalArgumentException("count must be a whole number but was '" + value + "'");
        }
    }

    // Stricter than Boolean.parseBoolean, which turns any typo into false. Blank means false.
    private static boolean parseBoolean(String value, String column) {
        if (value == null || value.isBlank()) {
            return false;
        }
        switch (value.trim().toUpperCase()) {
            case "TRUE": case "YES": case "Y": case "1":
                return true;
            case "FALSE": case "NO": case "N": case "0":
                return false;
            default:
                throw new IllegalArgumentException(column + " must be true or false but was '" + value + "'");
        }
    }

    // "LADDER;ANIMAL_CARRIER" -> two Equipment objects. Blank means no special requirements.
    private static List<Equipment> parseEquipment(String field) throws RescueSystemException {
        List<Equipment> items = new ArrayList<>();
        if (field == null || field.isBlank()) {
            return items;
        }
        for (String name : field.split(LIST_SEPARATOR)) {
            if (!name.isBlank()) {
                items.add(new Equipment(name));
            }
        }
        return items;
    }

    // Same checks the RescueIncident constructor makes, run early so no ID is wasted.
    private static void validateBeforeId(String animalType, int count, boolean specialCondition,
                                         String condition, String location) throws RescueSystemException {
        AnimalFactory.create(animalType, count, specialCondition); // throws for bad type or count < 1

        String cleanedCondition = condition == null ? "" : condition.trim().toUpperCase();
        if (!Constants.VALID_CONDITIONS.contains(cleanedCondition)) {
            throw new InvalidPriorityException("Invalid condition '" + condition + "'. Valid conditions: "
                    + String.join(", ", Constants.VALID_CONDITIONS) + ".");
        }
        if (location == null || location.isBlank()) {
            throw new MissingLocationException();
        }
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private String prefix() {
        return sourceName + " line " + lineNumber + ": ";
    }
}