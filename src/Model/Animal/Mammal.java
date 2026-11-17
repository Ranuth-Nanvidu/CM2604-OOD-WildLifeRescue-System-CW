package Model.Animal;

import Exceptions.InvalidAnimalCountException;

import java.util.List;

/**
 * A mammal involved in a rescue incident (e.g. dog, cat, monkey, squirrel).
 */
public class Mammal extends Animal {

    public static final String CATEGORY = "MAMMAL";
    public static final String HANDLING_SKILL = "MAMMAL_HANDLING";

    private static final List<String> REQUIRED_SKILLS = List.of(HANDLING_SKILL);
    private static final int BASE_VULNERABILITY = 8;
    private static final int DEPENDENT_YOUNG_PENALTY = 4;

    // Mammal-specific state: young that still depend on a parent cannot survive alone.
    private final boolean hasDependentYoung;

    // Minimal constructor
    public Mammal(int count) throws InvalidAnimalCountException {
        this(count, false);
    }

    // Full constructor (constructor overloading)
    public Mammal(int count, boolean hasDependentYoung) throws InvalidAnimalCountException {
        super(count);
        this.hasDependentYoung = hasDependentYoung;
    }

    public boolean hasDependentYoung() {
        return hasDependentYoung;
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
        if(hasDependentYoung) {
            return BASE_VULNERABILITY + DEPENDENT_YOUNG_PENALTY;
        }
        return BASE_VULNERABILITY;
    }

    @Override
    public String toString() {
        String depend = "";
        if(hasDependentYoung) {
            depend = " (with dependent young)";
        }
        return super.toString() + depend;
    }
}