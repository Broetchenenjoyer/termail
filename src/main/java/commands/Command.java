package commands;

import java.util.HashMap;
import java.util.Set;
import java.util.StringJoiner;

public class Command {
    private final HashMap<String, Runner<?>> runners = new HashMap<>();
    private final HashMap<String, String> values = new HashMap<>();
    private Finisher finish = null;
    private Runner<?> starter = null;

    private boolean launchAfterProtokols = false;


    public Command addRunner(String name, Runner<?> r) {
        this.runners.put(name, r);
        return this;
    }



    public Command addRunner(String name, Runner<?> r, boolean starter) {
        if (starter && this.starter == null) {
            this.starter = r;
        } else {
            this.runners.put(name, r);
        }
        return this;
    }



    public Command addFinish(Finisher f) {
        finish = f;
        return this;
    }



    public Command launchAfterProtokols(boolean b) {
        this.launchAfterProtokols = b;
        return this;
    }



    private int getKeyCount(String key) {
        int result = 0;
        for (String s : values.keySet()) {
            if (s.startsWith(key) && Character.isDigit(s.charAt(key.length()))) {
                result++;
            }
        }
        return result;
    }



    private String resolveKey(String key) {
        for (String s : runners.keySet()) {
            if (key.contains(s)) {
                return s;
            }
        }
        return null;
    }



    /**
     * Idk, how I want to do this so this is my first itteration
     *
     * it should take the values you want for your runners and saves them with the key for the runner.
     * so once you want to run the command you dont need to go through all args again.
     * it takes the starting index of args to minimize time spent on itterating over the List and returns the index of the last used arg so you can skip the used ones in main.
     *
     * @return the index of the last used argument
     * @param start the index on which to start saving the values(so you dont have to go through the entire Array)
     * @param args the runtime arguments you set in your execution command
     */
    public int saveArgs(int start, String[] args) {
        int result = -1;

        for (int i = start; i < args.length; i++) {

            for (String key : runners.keySet()) {
                if (args[i].split("=")[0].equals(key)) {
                    values.put(key + getKeyCount(key), args[i]);
                    result = i;
                }
            }

            if (result + 1 < i) {
                break;
            }
        }
        return result;
    }



    public String run() {
        StringJoiner reply = new StringJoiner("\n");
        for (var set : values.entrySet()) {
            reply.add(runners.get(resolveKey(set.getKey())).execute(set.getValue()));
        }
        if (finish != null) {
            reply.add(finish.finish());
        }
        return reply.toString();
    }



    public Set<String> getParams() {
        return runners.keySet();
    }



    public boolean isLaunchAfterProtokols() {
        return launchAfterProtokols;
    }



    public String getExplanations() {
        StringJoiner result = new StringJoiner("\n");
        if(starter != null) {
            result.add("Starter:\n" + starter.explanation());
        }
        for (Runner<?> r : runners.values()) {
            result.add(r.explanation());
        }
        return result.toString();
    }
}
