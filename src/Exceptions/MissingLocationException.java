package Exceptions;


// Thrown when an incident is reported without a location, or with a blank one
public class MissingLocationException extends RescueSystemException {
    private static final long serialVersionUID = 1L;

    public MissingLocationException() {
        super("Location is required. Please provide an approximate location for the incident.");
    }

    public MissingLocationException(String message) {
        super(message);
    }
}