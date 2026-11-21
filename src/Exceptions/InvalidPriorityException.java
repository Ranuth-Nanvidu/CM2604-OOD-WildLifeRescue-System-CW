package Exceptions;

// Thrown when priority information is invalid
public class InvalidPriorityException extends RescueSystemException {
    private static final long serialVersionUID = 1L;

    public InvalidPriorityException(String message) {
        super(message);
    }
}