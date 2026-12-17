package commands;

import java.util.HashMap;
import java.util.Set;
import java.util.StringJoiner;

public class Command {
    private final HashMap<String, Runner<?>> runners = new HashMap<>();
    private final HashMap<String, String> values = new HashMap<>();
    private Finisher finish = null;
    private String starterKey = null;

    private boolean launchAfterProtokols = false;


    public Command addRunner(String name, Runner<?> r) {
        this.runners.put(name, r);
        return this;
    }



    public Command addRunner(String name, Runner<?> r, boolean starter) {
        if (starter && starterKey == null) {
            starterKey = name;
        }
        this.runners.put(name, r);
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
        if (starterKey != null) {
            reply.add(runners.get(starterKey).execute(starterKey + (getKeyCount(starterKey) - 1)));
        }

        for (var set : values.entrySet()) {
            if (runners.get(resolveKey(set.getKey())) == null) {
                continue;
            }
            reply.add(runners.get(resolveKey(set.getKey())).execute(set.getValue()));
        }

        if (finish != null) {
            reply.add(finish.finish());
        }
        return reply.toString();
    }



    public String[] getArguments() {
        return runners.keySet().toArray(new String[0]);
    }



    public boolean isLaunchAfterProtokols() {
        return launchAfterProtokols;
    }



    public String getExplanations() {
        StringJoiner result = new StringJoiner("\n");
        if (starterKey != null) {
            result.add("Starter:\n" + runners.get(starterKey).explanation());
        }
        for (Runner<?> r : runners.values()) {
            result.add(r.explanation());
        }
        return result.toString();
    }
}
