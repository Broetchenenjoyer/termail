package commands;

public interface Runner<T> {
    public String run(T value);

    public default T parse(String s) {
        try {
            return (T) s.split("=")[1];
        } catch (IndexOutOfBoundsException e) {
            return null;
        }
    }

    public String explanation();

    public default String execute(String s) {
        return run(parse(s));
    }
}
