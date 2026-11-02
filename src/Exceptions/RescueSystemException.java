package Exceptions;

// Base class for every custom exception in the system
public class RescueSystemException extends Exception {
    public RescueSystemException(String message) {
        super(message);
    }

    // Used when wrapping a lower-level exception
    public RescueSystemException(String message, Throwable cause) {
        super(message, cause);
    }
}
