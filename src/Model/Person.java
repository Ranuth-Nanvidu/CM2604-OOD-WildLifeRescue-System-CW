package Model;

import Exceptions.RescueSystemException;

// Abstract parent of every person in the system (Reporter, TeamMember).
public abstract class Person {
    // Starts with a letter; then letters, spaces, dots, apostrophes or hyphens.
    // This also keeps the CSV delimiters ',' ';' ':' out of names.
    private static final String NAME_PATTERN = "\\p{L}[\\p{L} .'-]*";

    // Optional '+', then 9 to 12 digits (checked after spaces and hyphens are removed).
    // Accepts EX: 0771234567, 077-123 4567 and +94771234567.
    private static final String PHONE_PATTERN = "\\+?\\d{9,12}";

    private final String name;
    private String contactNumber;

    protected Person(String name, String contactNumber) throws RescueSystemException {
        this.name = validateName(name);
        setContactNumber(contactNumber);
    }

    public String getName() {
        return name;
    }

    public String getContactNumber() {
        return contactNumber;
    }

    /**
     * Validated setter: a contact number can change, but never to an invalid value.
     * Final so subclasses cannot override it, because the constructor calls it
     * (calling an overridable method from a constructor is unsafe).
     */
    public final void setContactNumber(String contactNumber) throws RescueSystemException {
        if (contactNumber == null || contactNumber.isBlank()) {
            throw new RescueSystemException("Contact number is required for " + name + ".");
        }
        String cleaned = contactNumber.trim().replaceAll("[\\s-]", "");
        if (!cleaned.matches(PHONE_PATTERN)) {
            throw new RescueSystemException("Invalid contact number: '" + contactNumber.trim()
                    + "'. Use 9-12 digits, EX: 0771234567 or +94771234567.");
        }
        this.contactNumber = cleaned;
    }

    public abstract String getRole();

    // Calls the abstract getRole(), so the subclass's version runs (polymorphism).
    @Override
    public String toString() {
        return name + " (" + getRole() + ")";
    }

    private static String validateName(String name) throws RescueSystemException {
        if (name == null || name.isBlank()) {
            throw new RescueSystemException("Name cannot be blank.");
        }
        String cleaned = name.trim().replaceAll("\\s+", " ");
        if (!cleaned.matches(NAME_PATTERN)) {
            throw new RescueSystemException("Invalid name: '" + cleaned
                    + "'. Use letters, spaces, dots, apostrophes or hyphens only.");
        }
        return cleaned;
    }
}