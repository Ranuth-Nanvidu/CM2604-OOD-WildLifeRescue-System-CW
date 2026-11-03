package Model.Animal;

import Exceptions.InvalidAnimalCountException;

import java.util.List;

public abstract class Animal {
    private final int count;

    // Protected so only subclasses can create animals
    protected Animal(int count) throws InvalidAnimalCountException {
        if(count < 1) {
            throw new InvalidAnimalCountException("Number Of Animals Must Be At Least 1, But We Got " + count);
        }
        this.count = count;
    }

    public int getCount() {
        return count;
    }

    // return category label, EX: "BIRD". Used for team compatibility checks
    public abstract String getCategory();

    // return skills a rescue team needs to handle this animal type
    public abstract List<String> getRequiredSkills();

    // return extra points added to the incident's priority score for this animal type
    public abstract int getVulnerabilityScore();

    /**
     * Concrete method that relies on the abstract ones:
     * the correct subclass version of getCategory() runs at runtime.
     */
    @Override
    public String toString() {
        return getCategory() + " x" + count;
    }
}
