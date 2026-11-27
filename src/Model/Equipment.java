package Model;

import Exceptions.RescueSystemException;

// A piece of rescue equipment, EX: LADDER, NET, ANIMAL_CARRIER.
public final class Equipment {

    // Upper-case letters, digits and underscores only, so ',' and ';' never reach the CSV.
    private static final String NAME_PATTERN = "[A-Z0-9_]+";

    private final String name;
    private final String description;

    // Minimal constructor.
    public Equipment(String name) throws RescueSystemException {
        this(name, "");
    }

    // Full constructor (constructor overloading).
    public Equipment(String name, String description) throws RescueSystemException {
        this.name = normaliseName(name);
        if(description == null) {
            this.description = "";
        }
        else {
            this.description = description.trim();
        }
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    // Turns "animal carrier", " Animal-Carrier " and "ANIMAL_CARRIER" into ANIMAL_CARRIER.
    public static String normaliseName(String name) throws RescueSystemException {
        if (name == null || name.isBlank()) {
            throw new RescueSystemException("Equipment name cannot be blank.");
        }
        String cleaned = name.trim().toUpperCase().replaceAll("[\\s-]+", "_");
        if (!cleaned.matches(NAME_PATTERN)) {
            throw new RescueSystemException("Invalid equipment name: '" + name.trim()
                    + "'. Use letters, digits and spaces only.");
        }
        return cleaned;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Equipment)) {
            return false;
        }
        return name.equals(((Equipment) o).name);
    }

    // Must agree with equals(): equal objects must have equal hash codes (needed by HashSet/HashMap).
    @Override
    public int hashCode() {
        return name.hashCode();
    }

    @Override
    public String toString() {
        return name;
    }
}