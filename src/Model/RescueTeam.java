package Model;

import Exceptions.InvalidTeamException;
import Exceptions.RescueSystemException;
import Exceptions.TeamUnavailableException;
import Model.Animal.AnimalFactory;
import Util.Constants;

import java.util.*;
import java.util.stream.Collectors;

public class RescueTeam implements Contactable {
    // Column order used by toCsvRow()
    public static final String CSV_HEADER = "teamId,members,animalCategories,skills,equipment,"
            + "status,maxSimultaneous,currentWorkload,baseLocation";

    private static final String ID_PATTERN = "[A-Z0-9_-]+";
    private static final String CODE_PATTERN = "[A-Z0-9_]+";

    // ---- Set once in the constructor ----
    private final String teamId;
    private final Set<String> animalCategories;
    private final Set<String> skills;
    private final List<Equipment> equipment;
    private final int maxSimultaneous;
    private final String baseLocation;

    // ---- Changes over time (guarded by synchronized) ----
    private final List<TeamMember> members;
    private String status;
    private int currentWorkload;

    // Minimal constructor for the console
    public RescueTeam(String teamId, List<TeamMember> members, Collection<String> animalCategories,
                      Collection<String> skills, Collection<Equipment> equipment, int maxSimultaneous)
            throws RescueSystemException {
        this(teamId, members, animalCategories, skills, equipment, maxSimultaneous,
                Constants.AVAILABLE, 0, "");
    }

    // Full constructor
    public RescueTeam(String teamId, List<TeamMember> members, Collection<String> animalCategories,
                      Collection<String> skills, Collection<Equipment> equipment, int maxSimultaneous,
                      String status, int currentWorkload, String baseLocation)
            throws RescueSystemException {
        this.teamId = validateTeamId(teamId);

        if (members == null || members.isEmpty()) {
            throw new InvalidTeamException("Team " + this.teamId + " must have at least one member.");
        }
        this.members = new ArrayList<>();
        for (TeamMember member : members) {
            addMemberUnchecked(member);
        }

        this.animalCategories = validateCategories(animalCategories, this.teamId);
        this.skills = validateSkills(skills, this.teamId);
        this.equipment = equipment == null ? List.of() : List.copyOf(new LinkedHashSet<>(equipment));

        if (maxSimultaneous < 1) {
            throw new InvalidTeamException("Team " + this.teamId
                    + ": maximum simultaneous incidents must be at least 1, but got " + maxSimultaneous + ".");
        }
        this.maxSimultaneous = maxSimultaneous;

        String cleanedStatus = validateStatus(status, this.teamId);
        if (currentWorkload < 0 || currentWorkload > maxSimultaneous) {
            throw new InvalidTeamException("Team " + this.teamId + ": workload must be between 0 and "
                    + maxSimultaneous + ", but got " + currentWorkload + ".");
        }
        if (cleanedStatus.equals(Constants.AVAILABLE) && currentWorkload == maxSimultaneous) {
            throw new InvalidTeamException("Team " + this.teamId
                    + " cannot be AVAILABLE when it is already at its maximum workload.");
        }
        this.status = cleanedStatus;
        this.currentWorkload = currentWorkload;

        this.baseLocation = baseLocation == null ? "" : baseLocation.trim();
    }

    // ---- Getters ----
    public String getTeamId() {
        return teamId;
    }

    public Set<String> getAnimalCategories() {
        return animalCategories; // already unmodifiable
    }

    public Set<String> getSkills() {
        return skills; // already unmodifiable
    }

    public List<Equipment> getEquipment() {
        return equipment; // already immutable
    }

    public int getMaxSimultaneous() {
        return maxSimultaneous;
    }

    public String getBaseLocation() {
        return baseLocation;
    }

    public synchronized List<TeamMember> getMembers() {
        return List.copyOf(members);
    }

    // The first member leads the team and is its contact person.
    public synchronized TeamMember getTeamLead() {
        return members.get(0);
    }

    public synchronized String getStatus() {
        return status;
    }

    public synchronized int getCurrentWorkload() {
        return currentWorkload;
    }

    public synchronized boolean isAvailable() {
        return status.equals(Constants.AVAILABLE) && currentWorkload < maxSimultaneous;
    }

    // ---- Matching ----
    public boolean canHandle(String animalCategory) {
        return animalCategory != null && animalCategories.contains(animalCategory.trim().toUpperCase());
    }

    public boolean hasSkills(Collection<String> requiredSkills) {
        if (requiredSkills == null) {
            return true;
        }
        for (String skill : requiredSkills) {
            if (skill == null || !skills.contains(toCode(skill))) {
                return false;
            }
        }
        return true;
    }

    public boolean hasEquipment(Collection<Equipment> requiredEquipment) {
        return requiredEquipment == null || equipment.containsAll(requiredEquipment);
    }

    public List<String> getMissingEquipment(Collection<Equipment> requiredEquipment) {
        List<String> missing = new ArrayList<>();
        if (requiredEquipment != null) {
            for (Equipment item : requiredEquipment) {
                if (!equipment.contains(item)) {
                    missing.add(item.getName());
                }
            }
        }
        return missing;
    }

    // ---- Workload And Status ----
    /**
     * Takes on one more incident. The check and the update happen inside one lock,
     * so concurrent assignments cannot exceed maxSimultaneous.
     * The status becomes ASSIGNED when the team reaches its limit.
     */
    public synchronized void takeIncident() throws TeamUnavailableException {
        if (!status.equals(Constants.AVAILABLE) || currentWorkload >= maxSimultaneous) {
            throw new TeamUnavailableException(teamId,
                    status + ", workload " + currentWorkload + "/" + maxSimultaneous);
        }
        currentWorkload++;
        if (currentWorkload == maxSimultaneous) {
            status = Constants.TEAM_ASSIGNED;
        }
    }

    // Frees one incident slot
    public synchronized void releaseIncident() {
        if (currentWorkload > 0) {
            currentWorkload--;
        }
        if (status.equals(Constants.TEAM_ASSIGNED) && currentWorkload < maxSimultaneous) {
            status = Constants.AVAILABLE;
        }
    }

    // Manual status change by the coordinator
    public synchronized void setStatus(String newStatus) throws InvalidTeamException {
        String cleaned = validateStatus(newStatus, teamId);
        if (cleaned.equals(Constants.AVAILABLE) && currentWorkload >= maxSimultaneous) {
            throw new InvalidTeamException("Team " + teamId
                    + " cannot be AVAILABLE while it is at its maximum workload.");
        }
        status = cleaned;
    }

    // ---- Members ----
    public synchronized void addMember(TeamMember member) throws InvalidTeamException {
        addMemberUnchecked(member);
    }

    public synchronized void removeMember(String memberId) throws InvalidTeamException {
        if (memberId == null || memberId.isBlank()) {
            throw new InvalidTeamException("Member ID cannot be blank.");
        }
        if (members.size() == 1) {
            throw new InvalidTeamException("Cannot remove the last member of team " + teamId + ".");
        }
        String target = memberId.trim().toUpperCase();
        boolean removed = members.removeIf(m -> m.getMemberId().equals(target));
        if (!removed) {
            throw new InvalidTeamException("Team " + teamId + " has no member with ID " + target + ".");
        }
    }

    // ---- Contactable, Equality, Output ----
    @Override
    public synchronized String getContactDetails() {
        TeamMember lead = members.get(0);
        return "Team " + teamId + " - lead " + lead.getName() + ", " + lead.getContactNumber();
    }

    // Two teams are the same if they have the same team ID.
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        return teamId.equals(((RescueTeam) o).teamId);
    }

    @Override
    public int hashCode() {
        return teamId.hashCode();
    }

    /**
     * One line of teams.csv, in the column order of CSV_HEADER.
     * Lists inside a column are separated by ';'. Each member is id:name:contact:specialization.
     */
    public synchronized String toCsvRow() {
        String memberField = members.stream()
                .map(TeamMember::toCsvField)
                .collect(Collectors.joining(";"));
        String equipmentField = equipment.stream()
                .map(Equipment::getName)
                .collect(Collectors.joining(";"));

        return String.join(",",
                teamId,
                memberField,
                String.join(";", animalCategories),
                String.join(";", skills),
                equipmentField,
                status,
                String.valueOf(maxSimultaneous),
                String.valueOf(currentWorkload),
                csvText(baseLocation));
    }

    @Override
    public synchronized String toString() {
        return teamId + " [" + status + ", " + currentWorkload + "/" + maxSimultaneous + "] "
                + "animals: " + String.join(", ", animalCategories)
                + " | skills: " + String.join(", ", skills)
                + " | equipment: " + (equipment.isEmpty() ? "none" : equipment)
                + " | members: " + members.size();
    }

    // ---- Validation Helpers ----
    // Private, so it is safe to call from the constructor (it cannot be overridden).
    private void addMemberUnchecked(TeamMember member) throws InvalidTeamException {
        if (member == null) {
            throw new InvalidTeamException("Team " + teamId + ": a team member cannot be null.");
        }
        if (members.contains(member)) {   // uses TeamMember.equals() on member ID
            throw new InvalidTeamException("Team " + teamId + " already has member " + member.getMemberId() + ".");
        }
        members.add(member);
    }

    private static String validateTeamId(String teamId) throws InvalidTeamException {
        if (teamId == null || teamId.isBlank()) {
            throw new InvalidTeamException("Team ID cannot be blank.");
        }
        String cleaned = teamId.trim().toUpperCase();
        if (!cleaned.matches(ID_PATTERN)) {
            throw new InvalidTeamException("Invalid team ID: '" + teamId.trim()
                    + "'. Use letters, digits, '_' or '-' only, e.g. T01.");
        }
        return cleaned;
    }

    private static Set<String> validateCategories(Collection<String> categories, String teamId)
            throws InvalidTeamException {
        if (categories == null || categories.isEmpty()) {
            throw new InvalidTeamException("Team " + teamId + " must handle at least one animal category.");
        }
        Set<String> cleaned = new LinkedHashSet<>();
        for (String category : categories) {
            if (!AnimalFactory.isValidType(category)) {
                throw new InvalidTeamException("Team " + teamId + ": unknown animal category '" + category
                        + "'. Valid categories: " + String.join(", ", AnimalFactory.VALID_TYPES) + ".");
            }
            cleaned.add(category.trim().toUpperCase());
        }
        return Collections.unmodifiableSet(cleaned);
    }

    private static Set<String> validateSkills(Collection<String> skills, String teamId)
            throws InvalidTeamException {
        if (skills == null || skills.isEmpty()) {
            throw new InvalidTeamException("Team " + teamId + " must have at least one rescue skill.");
        }
        Set<String> cleaned = new LinkedHashSet<>();
        for (String skill : skills) {
            String code = skill == null ? "" : toCode(skill);
            if (!code.matches(CODE_PATTERN)) {
                throw new InvalidTeamException("Team " + teamId + ": invalid skill '" + skill + "'.");
            }
            cleaned.add(code);
        }
        return Collections.unmodifiableSet(cleaned);
    }

    private static String validateStatus(String status, String teamId) throws InvalidTeamException {
        String cleaned = status == null ? "" : status.trim().toUpperCase();
        if (!Constants.VALID_TEAM_STATUSES.contains(cleaned)) {
            throw new InvalidTeamException("Team " + teamId + ": invalid status '" + status
                    + "'. Valid statuses: " + String.join(", ", Constants.VALID_TEAM_STATUSES) + ".");
        }
        return cleaned;
    }

    private static String toCode(String value) {
        return value.trim().toUpperCase().replaceAll("[\\s-]+", "_");
    }

    private static String csvText(String value) {
        if (value.contains(",") || value.contains("\"")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}