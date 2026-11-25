package Service;

import Model.Equipment;
import Model.RescueIncident;
import Model.RescueTeam;
import Util.Constants;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Finds the rescue teams that can handle an incident by checking:
 *   a) animal type compatibility
 *   b) required skills
 *   c) required equipment
 *   d) availability
 *   e) current workload
 */

public class TeamMatcher {
    public List<RescueTeam> findSuitableTeams(RescueIncident incident, Collection<RescueTeam> teams) {
        if (incident == null || teams == null) {
            return List.of();
        }
        return teams.stream()
                .filter(team -> isSuitable(incident, team))
                .sorted(Comparator.comparingInt(RescueTeam::getCurrentWorkload)
                        .thenComparing((RescueTeam team) -> !isNearby(incident, team)) // false sorts first
                        .thenComparing(RescueTeam::getTeamId))
                .collect(Collectors.toList());
    }

    public RescueTeam findBestTeam(RescueIncident incident, Collection<RescueTeam> teams) {
        List<RescueTeam> suitable = findSuitableTeams(incident, teams);
        return suitable.isEmpty() ? null : suitable.get(0);
    }

    public boolean isSuitable(RescueIncident incident, RescueTeam team) {
        return getUnsuitableReasons(incident, team).isEmpty();
    }

    /**
     * Lists every reason a team can't take the incident. Used by isSuitable(), and by the
     * console to explain to the coordinator why no team was found.
     */
    public List<String> getUnsuitableReasons(RescueIncident incident, RescueTeam team) {
        List<String> reasons = new ArrayList<>();

        if (!Constants.AVAILABLE.equals(team.getStatus())) {
            reasons.add("status is " + team.getStatus());
        }
        if (team.getCurrentWorkload() >= team.getMaxSimultaneous()) {
            reasons.add("already handling " + team.getCurrentWorkload()
                    + " of " + team.getMaxSimultaneous() + " incidents");
        }
        String category = incident.getAnimal().getCategory();
        if (!team.canHandle(category)) {
            reasons.add("does not handle " + category);
        }
        List<String> missingSkills = findMissingSkills(incident, team);
        if (!missingSkills.isEmpty()) {
            reasons.add("missing skills " + missingSkills);
        }
        List<String> missingEquipment = findMissingEquipment(incident, team);
        if (!missingEquipment.isEmpty()) {
            reasons.add("missing equipment " + missingEquipment);
        }
        return reasons;
    }

    public List<String> findMissingSkills(RescueIncident incident, RescueTeam team) {
        return incident.getRequiredSkills().stream()
                .filter(skill -> !team.getSkills().contains(skill))
                .distinct()
                .collect(Collectors.toList());
    }

    public List<String> findMissingEquipment(RescueIncident incident, RescueTeam team) {
        return incident.getSpecialRequirements().stream()
                .filter(item -> !team.getEquipment().contains(item))
                .map(Equipment::getName)
                .distinct()
                .collect(Collectors.toList());
    }

    // Simple location ranking: the team counts as nearby if the incident's location mentions the team's base area.
    private boolean isNearby(RescueIncident incident, RescueTeam team) {
        String base = team.getBaseLocation();
        String location = incident.getLocation();
        if (base == null || base.isBlank() || location == null) {
            return false;
        }
        return location.toLowerCase().contains(base.trim().toLowerCase());
    }
}