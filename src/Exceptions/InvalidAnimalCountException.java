package Exceptions;

// Thrown when the number of animals involved is less than 1
public class InvalidAnimalCountException extends RescueSystemException {
    public InvalidAnimalCountException(String message) {
        super(message);
    }
}
