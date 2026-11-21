package Model;

import Exceptions.RescueSystemException;

/**
 * The person who reports an incident: a member of the public or a staff member.
 * Inherits name and contact number from Person, and is Contactable.
 */
public class Reporter extends Person implements Contactable {
    public static final String ROLE_PUBLIC = "REPORTER";
    public static final String ROLE_STAFF = "STAFF_REPORTER";

    private static final String EMAIL_PATTERN = "[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+";

    private final String email;      // optional: stored as "" when not given
    private final boolean staff;     // true = staff member, false = member of the public

    // Minimal constructor.
    public Reporter(String name, String contactNumber) throws RescueSystemException {
        this(name, contactNumber, "", false);
    }

    // Full constructor (constructor overloading).
    public Reporter(String name, String contactNumber, String email, boolean staff)
            throws RescueSystemException {
        super(name, contactNumber);
        this.email = validateEmail(email);
        this.staff = staff;
    }

    public String getEmail() {
        return email;
    }

    public boolean hasEmail() {
        return !email.isEmpty();
    }

    public boolean isStaff() {
        return staff;
    }

    @Override
    public String getRole() {
        if(staff) {
            return ROLE_STAFF;
        }
        return ROLE_PUBLIC;
    }

    @Override
    public String getContactDetails() {
        return getName() + ", " + getContactNumber() + (hasEmail() ? ", " + email : "");
    }

    private static String validateEmail(String email) throws RescueSystemException {
        if (email == null || email.isBlank()) {
            return "";
        }
        String cleaned = email.trim().toLowerCase();
        if (!cleaned.matches(EMAIL_PATTERN)) {
            throw new RescueSystemException("Invalid email address: '" + email.trim() + "'.");
        }
        return cleaned;
    }
}