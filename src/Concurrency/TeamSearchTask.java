package Concurrency;

import Model.RescueIncident;
import Model.RescueTeam;
import Service.TeamMatcher;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.Callable;

/**
 * Finds the suitable teams for one pending incident.
 * One task is created per pending incident, so the searches run in parallel.
 *
 * Search only: the task never assigns a team. The coordinator still chooses,
 * and RescueTeam.takeIncident() re-checks availability inside a lock at assignment time,
 * because a team that was free during the search may have been taken since.
 */
public class TeamSearchTask implements Callable<List<RescueTeam>> {

    private final RescueIncident incident;
    private final Collection<RescueTeam> teams;
    private final TeamMatcher teamMatcher;

    public TeamSearchTask(RescueIncident incident, Collection<RescueTeam> teams, TeamMatcher teamMatcher) {
        if (incident == null || teams == null || teamMatcher == null) {
            throw new IllegalArgumentException("An incident, a team list and a TeamMatcher are required");
        }
        this.incident = incident;
        this.teams = List.copyOf(teams); // own copy: later changes to the caller's list don't affect this task
        this.teamMatcher = teamMatcher;
    }

    // Runs on a worker thread.
    @Override
    public List<RescueTeam> call() {
        List<RescueTeam> suitable = teamMatcher.findSuitableTeams(incident, teams);

        String found = suitable.isEmpty() ? "no suitable team" : suitable.size() + " suitable team(s), best "
                + suitable.get(0).getTeamId();
        System.out.println("[" + Thread.currentThread().getName() + "] "
                + incident.getIncidentId() + " -> " + found);

        return List.copyOf(suitable); // immutable, so the result can be shared safely
    }

    public RescueIncident getIncident() {
        return incident;
    }
}