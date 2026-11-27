package Model.Animal;

import Exceptions.InvalidAnimalCountException;

import java.util.List;

/**
 * A reptile involved in a rescue incident (EX: snake, monitor lizard, turtle).
 */
public class Reptile extends Animal {
    public static final String CATEGORY = "REPTILE";
    public static final String HANDLING_SKILL = "REPTILE_HANDLING";
    public static final String VENOM_SKILL = "VENOM_SAFETY";

    private static final List<String> STANDARD_SKILLS = List.of(HANDLING_SKILL);
    private static final List<String> VENOMOUS_SKILLS = List.of(HANDLING_SKILL, VENOM_SKILL);
    private static final int BASE_VULNERABILITY = 6;

    // Reptile-specific state: a venomous reptile needs a team trained in venom safety.
    private final boolean venomous;

    // Minimal constructor
    public Reptile(int count) throws InvalidAnimalCountException {
        this(count, true);
    }

    // Full constructor (constructor overloading).
    public Reptile(int count, boolean venomous) throws InvalidAnimalCountException {
        super(count);
        this.venomous = venomous;
    }

    public boolean isVenomous() {
        return venomous;
    }

    @Override
    public String getCategory() {
        return CATEGORY;
    }

    // Unlike the other animals, the required skills change with the reptile's state.
    @Override
    public List<String> getRequiredSkills() {
        if(venomous) {
            return VENOMOUS_SKILLS;
        }
        return STANDARD_SKILLS;
    }

    @Override
    public int getVulnerabilityScore() {
        return BASE_VULNERABILITY;
    }

    @Override
    public String toString() {
        String venomLabel = "";
        if(venomous) {
            venomLabel = " (venomous)";
        }
        return super.toString() + venomLabel;
    }
}