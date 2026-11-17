package Model.Animal;

import Exceptions.InvalidAnimalCountException;

import java.util.List;

/**
 * An amphibian involved in a rescue incident (e.g. frog, toad).
 */
public class Amphibian extends Animal {
    public static final String CATEGORY = "AMPHIBIAN";
    public static final String HANDLING_SKILL = "AMPHIBIAN_HANDLING";

    private static final List<String> REQUIRED_SKILLS = List.of(HANDLING_SKILL);
    private static final int BASE_VULNERABILITY = 7;
    private static final int DEHYDRATION_PENALTY = 5;

    // Amphibian-specific state: amphibians dry out quickly away from water or damp ground.
    private final boolean atDehydrationRisk;

    // Minimal constructor
    public Amphibian(int count) throws InvalidAnimalCountException {
        this(count, false);
    }

    // Full constructor (constructor overloading).
    public Amphibian(int count, boolean atDehydrationRisk) throws InvalidAnimalCountException {
        super(count);
        this.atDehydrationRisk = atDehydrationRisk;
    }

    public boolean isAtDehydrationRisk() {
        return atDehydrationRisk;
    }

    @Override
    public String getCategory() {
        return CATEGORY;
    }

    @Override
    public List<String> getRequiredSkills() {
        return REQUIRED_SKILLS;
    }

    @Override
    public int getVulnerabilityScore() {
        if(atDehydrationRisk) {
            return BASE_VULNERABILITY + DEHYDRATION_PENALTY;
        }
        return BASE_VULNERABILITY;
    }

    @Override
    public String toString() {
        String dehydrationRisk = "";
        if(atDehydrationRisk) {
            dehydrationRisk = " (dehydration risk)";
        }
        return super.toString() + dehydrationRisk;
    }
}