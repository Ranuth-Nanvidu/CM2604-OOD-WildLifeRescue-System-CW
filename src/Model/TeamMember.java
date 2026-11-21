package Model;

import Exceptions.InvalidTeamException;
import Exceptions.RescueSystemException;

public class TeamMember extends Person {

    public static final String DEFAULT_SPECIALISATION = "GENERAL_RESCUER";

    // Upper-case letters, digits, underscores, hyphens.
    private static final String ID_PATTERN = "[A-Z0-9_-]+";
    // Upper-case code.
    private static final String CODE_PATTERN = "[A-Z0-9_]+";

    private final String memberId;
    private final String specialisation;

    // Minimal constructor
    public TeamMember(String memberId, String name, String contactNumber) throws RescueSystemException {
        this(memberId, name, contactNumber, DEFAULT_SPECIALISATION);
    }

    // Full constructor (constructor overloading).
    public TeamMember(String memberId, String name, String contactNumber, String specialisation)
            throws RescueSystemException {
        super(name, contactNumber);
        this.memberId = validateMemberId(memberId);
        this.specialisation = validateSpecialisation(specialisation);
    }

    public String getMemberId() {
        return memberId;
    }

    public String getSpecialisation() {
        return specialisation;
    }

    // A team member's role is their specialization.
    @Override
    public String getRole() {
        return specialisation;
    }

    /**
     * One member as a CSV sub-field: id:name:contact:specialization.
     * Members are separated by ';' inside the members' column.
     */
    public String toCsvField() {
        return memberId + ":" + getName() + ":" + getContactNumber() + ":" + specialisation;
    }

    // Two members are the same person if they have the same member ID.
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        return memberId.equals(((TeamMember) o).memberId);
    }

    // Must agree with equals(): equal objects must have equal hash codes (needed by HashSet/HashMap).
    @Override
    public int hashCode() {
        return memberId.hashCode();
    }

    @Override
    public String toString() {
        return memberId + " " + super.toString();
    }

    private static String validateMemberId(String memberId) throws InvalidTeamException {
        if (memberId == null || memberId.isBlank()) {
            throw new InvalidTeamException("Team member ID cannot be blank.");
        }
        String cleaned = memberId.trim().toUpperCase();
        if (!cleaned.matches(ID_PATTERN)) {
            throw new InvalidTeamException("Invalid team member ID: '" + memberId.trim()
                    + "'. Use letters, digits, '_' or '-' only, e.g. M01.");
        }
        return cleaned;
    }

    private static String validateSpecialisation(String specialisation) throws InvalidTeamException {
        if (specialisation == null || specialisation.isBlank()) {
            return DEFAULT_SPECIALISATION;
        }
        String cleaned = specialisation.trim().toUpperCase().replaceAll("[\\s-]+", "_");
        if (!cleaned.matches(CODE_PATTERN)) {
            throw new InvalidTeamException("Invalid specialisation: '" + specialisation.trim()
                    + "'. Use letters, digits and spaces only.");
        }
        return cleaned;
    }
}