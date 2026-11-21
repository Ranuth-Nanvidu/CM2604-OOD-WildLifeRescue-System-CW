package Exceptions;

// Thrown when an animal type is not recognized
public class InvalidAnimalTypeException extends RescueSystemException {
    private static final long serialVersionUID = 1L;

    private final String invalidType;

    public InvalidAnimalTypeException(String invalidType) {
        super("Invalid animal type: '" + invalidType
                + "'. Valid types are BIRD, MAMMAL, REPTILE, AMPHIBIAN.");
        this.invalidType = invalidType;
    }

    public String getInvalidType() {
        return invalidType;
    }
}
