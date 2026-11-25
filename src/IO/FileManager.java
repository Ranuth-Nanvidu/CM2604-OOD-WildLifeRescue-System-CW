package IO;

import Model.RescueIncident;
import Model.RescueTeam;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;

/**
 * All file access for the system :
 *   load incidents from CSV        -> loadIncidents()
 *   load teams from CSV            -> loadTeams()
 *   save new incidents             -> saveIncidents()
 *   save assignments and statuses  -> saveIncidents() + saveTeams()
 *   completed vs pending report    -> generateReport()
 *
 * Rows are written by the models' own toCsvRow() methods, under their CSV_HEADER,
 * and read back by CsvParser.
 *
 * Saving writes to a temporary file first and then renames it over the real file,
 * so a crash part-way through a save cannot leave a half-written CSV behind.
 */

public class FileManager {
    private static final Logger LOGGER = Logger.getLogger(FileManager.class.getName());

    // ---- Default locations (relative to the folder the program is run from) ----
    public static final Path DEFAULT_TEAMS_FILE = Paths.get("data", "teams.csv");
    public static final Path DEFAULT_INCIDENTS_FILE = Paths.get("data", "incidents.csv");
    public static final Path DEFAULT_REPORTS_DIR = Paths.get("reports");

    private static final DateTimeFormatter REPORT_FILE_STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss");
    private static final String BYTE_ORDER_MARK = "﻿";    // added by Excel to some UTF-8 files
    private static final String COMMENT_PREFIX = "#";

    private final Path teamsFile;
    private final Path incidentsFile;
    private final Path reportsDir;

    // Messages for rows skipped during the most recent load. Replaced (not added to) on every load.
    private volatile List<String> lastLoadWarnings = List.of();

    // Uses data/teams.csv, data/incidents.csv and reports/.
    public FileManager() throws IOException {
        this(DEFAULT_TEAMS_FILE, DEFAULT_INCIDENTS_FILE, DEFAULT_REPORTS_DIR);
    }

    // Constructor overloading
    public FileManager(Path teamsFile, Path incidentsFile, Path reportsDir) throws IOException {
        this.teamsFile = Objects.requireNonNull(teamsFile, "teamsFile");
        this.incidentsFile = Objects.requireNonNull(incidentsFile, "incidentsFile");
        this.reportsDir = Objects.requireNonNull(reportsDir, "reportsDir");

        createParentFolder(teamsFile);
        createParentFolder(incidentsFile);
        Files.createDirectories(reportsDir);
    }

    // ---- Loading ----
    // Loads data/teams.csv
    public List<RescueTeam> loadTeams() throws IOException {
        return loadTeams(teamsFile);
    }

    // Method overloading
    public List<RescueTeam> loadTeams(Path file) throws IOException {
        return loadRows(file, "team", CsvParser::parseTeam, RescueTeam::getTeamId);
    }

    // Loads data/incidents.csv
    public List<RescueIncident> loadIncidents() throws IOException {
        return loadIncidents(incidentsFile);
    }


    public List<RescueIncident> loadIncidents(Path file) throws IOException {
        return loadRows(file, "incident", CsvParser::parseIncident, RescueIncident::getIncidentId);
    }


    public List<String> getLastLoadWarnings() {
        return lastLoadWarnings;
    }

    // Shared loading logic for both files
    private <T> List<T> loadRows(Path file, String kind, Function<String, T> parser,
                                 Function<T, String> idOf) throws IOException {
        Objects.requireNonNull(file, "file");
        List<T> loaded = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();
        String fileName = file.getFileName().toString();

        // try-with-resources: the reader is closed even if reading fails part-way.
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String line;
            int lineNumber = 0;

            while ((line = reader.readLine()) != null) {
                lineNumber++;
                if (lineNumber == 1) {
                    line = line.replace(BYTE_ORDER_MARK, "");
                    if (isHeader(line)) {
                        continue;
                    }
                }
                if (line.isBlank() || line.trim().startsWith(COMMENT_PREFIX)) {
                    continue;
                }

                // Each row has its own try/catch, so one bad row never stops the whole load (brief 6f).
                try {
                    T item = parser.apply(line);
                    String id = idOf.apply(item).toUpperCase();
                    if (!seenIds.add(id)) {
                        throw new IllegalArgumentException("duplicate " + kind + " ID " + id);
                    }
                    loaded.add(item);
                }
                catch (IllegalArgumentException e) {
                    String message = fileName + " line " + lineNumber + " skipped: " + e.getMessage();
                    warnings.add(message);
                    LOGGER.warning(message);
                }
            }
        }
        catch (IOException e) {
            LOGGER.severe("Could not read " + file.toAbsolutePath() + ": " + e);
            throw e; // let the caller decide what to tell the user
        }

        lastLoadWarnings = List.copyOf(warnings);
        LOGGER.info("Loaded " + loaded.size() + " " + kind + "(s) from " + fileName
                + ", skipped " + warnings.size() + " row(s)");
        return loaded;
    }

    // The header row is recognized by its first column name, so a file without a header still loads.
    private static boolean isHeader(String line) {
        try {
            String firstColumn = CsvParser.splitLine(line).get(0);
            return firstColumn.equalsIgnoreCase("teamId") || firstColumn.equalsIgnoreCase("incidentId");
        }
        catch (IllegalArgumentException e) {
            return false; // not a valid header; the row parser will report it
        }
    }

    // ---- Saving ----
    // Saves every team (including status and current workload) to teams.csv.
    public synchronized void saveTeams(Collection<RescueTeam> teams) throws IOException {
        Objects.requireNonNull(teams, "teams");
        List<String> lines = new ArrayList<>();
        lines.add(RescueTeam.CSV_HEADER);
        lines.addAll(teams.stream()
                .sorted(Comparator.comparing(RescueTeam::getTeamId))
                .map(RescueTeam::toCsvRow)
                .collect(Collectors.toList()));

        writeSafely(teamsFile, lines);
        LOGGER.info("Saved " + teams.size() + " team(s) to " + teamsFile);
    }

    // Saves every incident (including priority, status and assigned team) to incidents.csv.
    public synchronized void saveIncidents(Collection<RescueIncident> incidents) throws IOException {
        Objects.requireNonNull(incidents, "incidents");
        List<String> lines = new ArrayList<>();
        lines.add(RescueIncident.CSV_HEADER);
        lines.addAll(incidents.stream()
                .sorted(Comparator.comparing(RescueIncident::getIncidentId))
                .map(RescueIncident::toCsvRow)
                .collect(Collectors.toList()));

        writeSafely(incidentsFile, lines);
        LOGGER.info("Saved " + incidents.size() + " incident(s) to " + incidentsFile);
    }

    // ---- Report ----
    // Writes reports/rescue_report_<date_time>.txt listing completed and pending incidents.
    public synchronized Path generateReport(Collection<RescueIncident> incidents) throws IOException {
        Objects.requireNonNull(incidents, "incidents");
        LocalDateTime now = LocalDateTime.now();
        String content = ReportGenerator.generate(incidents, now);

        Files.createDirectories(reportsDir);           // in case it was deleted while running
        Path reportFile = reportsDir.resolve("rescue_report_" + now.format(REPORT_FILE_STAMP) + ".txt");
        writeSafely(reportFile, content.lines().collect(Collectors.toList()));

        LOGGER.info("Report written to " + reportFile.toAbsolutePath());
        return reportFile;
    }

    // ---- Writing ----
    /**
     * Temp-file-then-rename:
     *   1. write everything to a temporary file in the same folder
     *   2. move it over the real file in one step
     * If step 1 fails, the real file is untouched. The temporary file is always cleaned up.
     */
    private void writeSafely(Path target, List<String> lines) throws IOException {
        Path folder = target.toAbsolutePath().getParent();
        Files.createDirectories(folder);
        Path temp = Files.createTempFile(folder, target.getFileName().toString() + ".", ".tmp");

        try {
            try (BufferedWriter writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                for (String line : lines) {
                    writer.write(line);
                    writer.newLine();
                }
            }
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            }
            catch (AtomicMoveNotSupportedException e) {
                // Some file systems cannot do an atomic move; a normal replace is the next best option.
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        }
        catch (IOException e) {
            LOGGER.severe("Could not write " + target.toAbsolutePath() + ": " + e);
            throw e;
        }
        finally {
            deleteQuietly(temp); // does nothing if the move already succeeded
        }
    }

    private static void deleteQuietly(Path temp) {
        try {
            Files.deleteIfExists(temp);
        }
        catch (IOException e) {
            // Not worth failing the save over; only a leftover .tmp file remains.
            LOGGER.log(Level.WARNING, "Could not delete temporary file " + temp, e);
        }
    }

    private static void createParentFolder(Path file) throws IOException {
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
    }

    // ---- Getters ----
    public Path getTeamsFile() {
        return teamsFile;
    }

    public Path getIncidentsFile() {
        return incidentsFile;
    }

    public Path getReportsDir() {
        return reportsDir;
    }
}