package Exceptions;

//Thrown when team information is invalid
public class InvalidTeamException extends RescueSystemException {

    private static final long serialVersionUID = 1L;

    public InvalidTeamException(String message) {
        super(message);
    }
}