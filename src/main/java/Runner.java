public interface Runner<T> {
    public String run(T value);

    public T parse(String s);

    public String explanation();

    public default String execute(String s) {
        return run(parse(s));
    }
}
