package Exceptions;

// Base class for every custom exception in the system
public class RescueSystemException extends Exception {
    private static final long serialVersionUID = 1L;

    public RescueSystemException(String message) {
        super(message);
    }

    // Used when wrapping a lower-level exception
    public RescueSystemException(String message, Throwable cause) {
        super(message, cause);
    }
}
