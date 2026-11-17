package Model.Animal;

import Exceptions.InvalidAnimalCountException;
import java.util.List;

// A bird involved in a rescue incident.
public class Bird extends Animal {

    // Shared constants, instead of typing "BIRD" in several places
    public static final String CATEGORY = "BIRD";
    private static final List<String> REQUIRED_SKILLS = List.of("BIRD_HANDLING");
    private static final int BASE_VULNERABILITY = 10;
    private static final int GROUNDED_PENALTY = 5;

    // Bird-specific state: a bird that cannot fly is more exposed to traffic and predators
    private final boolean flightCapable;

    // Minimal constructor
    public Bird(int count) throws InvalidAnimalCountException {
        this(count, true);
    }

    // Full constructor (constructor overloading)
    public Bird(int count, boolean flightCapable) throws InvalidAnimalCountException {
        super(count);
        this.flightCapable = flightCapable;
    }

    public boolean isFlightCapable() {
        return flightCapable;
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
        if(flightCapable) {
            return BASE_VULNERABILITY;
        }
        return BASE_VULNERABILITY + GROUNDED_PENALTY;
    }

    @Override
    public String toString() {
        String grounded = "";
        if(flightCapable) {
            grounded = " (grounded)";
        }
        return super.toString() + grounded;
    }
}
