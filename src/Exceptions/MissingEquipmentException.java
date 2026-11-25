package Exceptions;

import java.util.List;

// Thrown when the coordinator tries to assign a team that lacks
public class MissingEquipmentException extends RescueSystemException {
    private static final long serialVersionUID = 1L;

    private final String teamId;
    private final List<String> missingEquipment;

    public MissingEquipmentException(String teamId, List<String> missingEquipment) {
        super("Team " + teamId + " is missing required equipment: "
                + String.join(", ", missingEquipment));
        this.teamId = teamId;
        this.missingEquipment = List.copyOf(missingEquipment); // defensive, immutable copy
    }

    public String getTeamId() {
        return teamId;
    }

    public List<String> getMissingEquipment() {
        return missingEquipment;
    }
}