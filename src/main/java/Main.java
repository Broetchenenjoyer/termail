import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.StringJoiner;

public class Main {
    private static SMTP smtp;
    private static Config cfg;
    private static HashMap<String, Command> commands = new HashMap<>();
    private static List<Command> postProtokolCommands = new ArrayList<>();

    private static boolean ui = true;
    private static boolean development = false;
    private static Path configPath = null;

    public static void main(String[] args) {
        initCommands();
        try {
            runArgs(args);

            try {
                cfg = new Config(configPath == null ? System.getProperty("user.home") + "/.config/termail/config.lua" : configPath.toString());
            } catch (RuntimeException e) {
                System.out.println(e.getMessage());
                return;
            }

            cfg.loginAll();
            smtp = new SMTP(cfg);

            runPostArgs();

            // Commands are no longer needed for anything so this hopefully clears a bit of Memory o_o
            commands = null;
            postProtokolCommands = null;
            args = null;

            if (ui) {
                new Tui(cfg, smtp);
            }

            cfg.logoutAll();

        } catch (Exception e) {
            System.err.println("Something unexpected happened: " + e.getMessage());
            if (development) {
                e.printStackTrace();
            }
        }
    }



    private static void runArgs(String[] args) {
        boolean unknown = false;
        for (int i = 0; i < args.length; i++) {
            Command c = commands.get(args[i].split("=")[0]);

            if (c == null) {
                unknown = true;
                System.err.println("Unknown argument: " + args[i]);
                continue;
            }

            if (c.isLaunchAfterProtokols()) {
                i = c.saveArgs(i, args);
                postProtokolCommands.add(c);
            } else {
                System.out.println(c.run(args));
            }
        }
        if (unknown) {
            System.err.println("Use \"help\" to get an overview of commands");
        }
    }

    private static void runPostArgs() {
        for (Command c : postProtokolCommands) {
            System.out.println(c.run());
        }
    }

    private static void initCommands() {
        commands.put("help", new Command().addRunner("help", new Runner<String>() {
            @Override
            public String run(String s) {
                StringJoiner reply = new StringJoiner("\n===================================================================================================================================================================\n\n");
                Main.ui = false;
                for (Command c : Main.commands.values()) {
                    reply.add(c.getExplanations());
                }
                return reply.toString();
            }

            @Override
            public String parse(String s) {
                return null;
            }

            @Override
            public String explanation() {
                return """
                help
                a hopefully helpfull explanation for the commands of termail
                """;
            }
        }));


        commands.put("dev", new Command().addRunner("dev", new Runner<String>() {
            @Override 
            public String run(String s){
                development = true;
                return "running in development mode";
            }

            @Override 
            public String parse(String s){
                return s;
            }

            @Override 
            public String explanation() {
                return """
                dev
                runs termail in development mode
                """;
            }
        }));


        commands.put("noui", new Command().addRunner("noui", new Runner<String>() {
            @Override
            public String run(String s) {
                Main.ui = false;
                return "running headless";
            }

            @Override
            public String parse(String s) {
                return null;
            }

            @Override
            public String explanation() {
                return """
                noui
                runs termail headless
                """;
            }
        }));


        commands.put("config-path", new Command().addRunner("config-path", new Runner<Path>() {
            @Override
            public String run(Path path) {
                Main.configPath = path;
                return "config at: " + path.toString();
            }

            @Override
            public Path parse(String s) {
                return Path.of(s.split("=")[1]);
            }

            @Override
            public String explanation() {
                return """
                config-path=your/path/to/your/config.lua
                sets the config path so if you know what you are doing you can put your config anywhere and have the programm work
                """;
            }
        }));


        commands.put("read", new Command().launchAfterProtokols(true).addRunner("read", new Runner<String>() {
            @Override
            public String run(String mail) {
                StringJoiner reply = new StringJoiner("");
                try {
                    for (EMail m : cfg.getIMAP(mail).getMails("INBOX", 0, 15)) {
                        reply.add(m.toString());
                    }
                } catch (IOException e) {
                    return "Could not retrieve mail from: " + mail;
                }
                return reply.toString();
            }

            @Override
            public String parse(String s) {
                return s.split("=")[1];
            }

            @Override
            public String explanation() {
                return """
                read=your@mail.com
                sets the mail you want to retrieve the inbox from
                """;
            }
        }));


        commands.put("send", new Command().launchAfterProtokols(true));
    }
}
