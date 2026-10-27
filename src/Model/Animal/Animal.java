package Model.Animal;

public abstract class Animal {
    private final int count;

    protected Animal(int count) {
        if(count < 1) {
            throw new IllegalArgumentException("Number Of Animals Must Be At Least 1, But We Got " + count);
        }
        this.count = count;
    }

    public int getCount() {
        return count;
    }
}
