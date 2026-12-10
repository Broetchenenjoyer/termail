import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

public class Main {
    private static SMTP smtp;
    private static Config cfg;

    private static boolean ui = true;
    private static String configPath = null;

    public static void main(String[] args) {
        try {
            runArgs(args);

            cfg = new Config(configPath == null ? System.getProperty("user.home") + "/.config/termail/config.lua" : configPath);

            cfg.loginAll();
            smtp = new SMTP(cfg);


            if (ui) {
                new Tui(cfg, smtp);
            }

            cfg.logoutAll();

        } catch (Exception e) {
            System.err.println("Idk what happend. I am sowy: " + e.getMessage());
            e.printStackTrace();
        }
    }



    private static void runArgs(String[] args) {
        try {
            for (String s : args) {
                String[] split = s.split("=");
                switch (split[0].trim()) {

                case "config-path" -> {
                    configPath = split[1];
                }

                case "noui" -> {
                    ui = false;
                }

                case "help" -> {
                    help();
                    return;
                }

                case "get_inbox" -> {
                }

                default -> {
                    System.err.println("unknown argument: " + s);
                    System.out.println("To get an overview of arguments run \"help\"");
                }
                }
            }
        } catch (IndexOutOfBoundsException ioobe) {
            System.err.println("Invalid arguments: " + ioobe.getMessage());
        }
    }

    public static void help() {
        System.out.println("""
            To send an E-Mail:
            use 'send'
            and specify: 'sender="" reciever="" subject="" message="" and optionally attachment={"", ""}'

            To run the programm without ui:
            use 'noui'

            To check your retrieve your E-Mails;
            use 'get_inbox=<Mail>'
            """);
    }
}
