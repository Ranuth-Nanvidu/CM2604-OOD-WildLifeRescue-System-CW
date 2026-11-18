package Model.Animal;

import Exceptions.InvalidAnimalCountException;
import Exceptions.InvalidAnimalTypeException;

import java.util.List;

/**
 * Factory pattern: turns a text value (from the console or a CSV row) into the correct Animal subclass.
 *
 * This is the only place in the system that decides which subclass to create,
 * so adding a new animal type means changing this class and nothing else.
 */
public final class AnimalFactory {
    // Every animal type the system accepts, built from the subclasses' own constants.
    public static final List<String> VALID_TYPES = List.of(
            Bird.CATEGORY, Mammal.CATEGORY, Reptile.CATEGORY, Amphibian.CATEGORY);

    // Utility class: only static methods, so it should never be instantiated.
    private AnimalFactory() {
    }

    // Creates an animal using each subclass's default for its special condition.
    public static Animal create(String type, int count)
            throws InvalidAnimalTypeException, InvalidAnimalCountException {

        switch (normalise(type)) {
            case Bird.CATEGORY:      return new Bird(count);
            case Mammal.CATEGORY:    return new Mammal(count);
            case Reptile.CATEGORY:   return new Reptile(count);
            case Amphibian.CATEGORY: return new Amphibian(count);
            default:                 throw new InvalidAnimalTypeException(type);
        }
    }

    // Overloaded version that also sets the subclass's own special condition, so the caller does not need to know which subclass it is dealing with.
    public static Animal create(String type, int count, boolean specialCondition)
            throws InvalidAnimalTypeException, InvalidAnimalCountException {

        switch (normalise(type)) {
            case Bird.CATEGORY:      return new Bird(count, !specialCondition); // grounded = not flight capable
            case Mammal.CATEGORY:    return new Mammal(count, specialCondition);
            case Reptile.CATEGORY:   return new Reptile(count, specialCondition);
            case Amphibian.CATEGORY: return new Amphibian(count, specialCondition);
            default:                 throw new InvalidAnimalTypeException(type);
        }
    }

    // Lets the console check input before asking for the rest of the details.
    public static boolean isValidType(String type) {
        try {
            return VALID_TYPES.contains(normalise(type));
        } catch (InvalidAnimalTypeException e) {
            return false;
        }
    }

    // Trims and uppercases the input so "bird", " Bird " and "BIRD" all match.
    private static String normalise(String type) throws InvalidAnimalTypeException {
        if (type == null || type.isBlank()) {
            throw new InvalidAnimalTypeException("(blank)");
        }
        return type.trim().toUpperCase();
    }
}