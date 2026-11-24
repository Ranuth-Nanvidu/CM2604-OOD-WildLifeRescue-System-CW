package Exceptions;

// Thrown when the coordinator tries to assign a team that is not AVAILABLE
public class TeamUnavailableException extends RescueSystemException {
    private static final long serialVersionUID = 1L;

    private final String teamId;
    private final String currentStatus;

    public TeamUnavailableException(String teamId, String currentStatus) {
        super("Team " + teamId + " cannot be assigned. Current status: " + currentStatus + ".");
        this.teamId = teamId;
        this.currentStatus = currentStatus;
    }

    public String getTeamId() {
        return teamId;
    }

    public String getCurrentStatus() {
        return currentStatus;
    }
}