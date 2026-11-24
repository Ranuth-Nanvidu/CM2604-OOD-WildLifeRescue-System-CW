package Model;

import Exceptions.InvalidTeamException;
import Exceptions.RescueSystemException;
import Util.Constants;

import java.util.*;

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


    @Override
    public String getContactDetails() {
        return "";
    }
}
