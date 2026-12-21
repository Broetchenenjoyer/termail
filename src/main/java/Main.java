import commands.*;
import data.*;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.StringJoiner;
import ui.*;
import web.*;

public class Main {
    private static SMTP smtp;
    private static Config cfg;
    private static HashMap<String[], Command> commands = new HashMap<>();
    private static List<Command> preProtokolCommands = new ArrayList<>();
    private static List<Command> postProtokolCommands = new ArrayList<>();
    private static EMail builder = new EMail();

    private static boolean ui = true;
    private static boolean development = false;
    private static Path configPath = null;

    public static void main(String[] args) {
        initCommands();
        try {
            computeArgs(args);
            runPreArgs();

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
            preProtokolCommands = null;
            args = null;
            builder = null;

            if (ui) {
                new Tui(cfg);
            }

            cfg.logoutAll();

        } catch (Exception e) {
            System.err.println("Something unexpected happened: " + e.getMessage());
            if (development) {
                e.printStackTrace();
            }
        }
    }



    private static void computeArgs(String[] args) {
        String[] names = new String[args.length];
        for (int k = 0; k < args.length; k++) {
            int eq = args[k].indexOf('=');
            names[k] = eq < 0 ? args[k] : args[k].substring(0, eq);
        }

        StringJoiner unknownArgs = null;

        for (int i = 0; i < args.length; i++) {
            Command best = null;
            int bestDistance = Integer.MAX_VALUE;
            int bestMatches = 0;

            for (Command cmd : commands.values()) {
                String[] keys = cmd.getArguments();
                int window = Math.min(keys.length, args.length - i);

                int matches = 0;
                boolean anchored = false;
                for (String key : keys) {
                    for (int j = 0; j < window; j++) {
                        if (key.equals(names[i + j])) {
                            matches++;
                            if (j == 0)
                                anchored = true;
                            break;
                        }
                    }
                }

                if (!anchored)
                    continue; // args[i] muss zum Command gehören

                int distance = keys.length - matches;
                if (distance < bestDistance || (distance == bestDistance && matches > bestMatches)) {
                    bestDistance = distance;
                    bestMatches = matches;
                    best = cmd;
                }
            }

            if (best == null) {
                if (unknownArgs == null)
                    unknownArgs = new StringJoiner("\n");
                unknownArgs.add("Unknown argument: " + args[i]);
                continue;
            }

            i = best.saveArgs(i, args);

            if (best.isLaunchAfterProtokols())
                postProtokolCommands.add(best);
            else
                preProtokolCommands.add(best);
        }

        if (unknownArgs != null) {
            System.err.println(unknownArgs);
            System.err.println("Use \"help\" to get an overview of commands");
        }
    }



    private static void runPreArgs() {
        for (Command c : preProtokolCommands) {
            System.out.println(c.run());
        }
    }



    private static void runPostArgs() {
        for (Command c : postProtokolCommands) {
            System.out.println(c.run());
        }
    }



    private static void initCommands() {
        commands.put(new String[] {"help"}, new Command().addRunner("help", new Runner<String>() {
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
            public String explanation() {
                return """
                help
                a hopefully helpfull explanation for the commands of termail
                """;
            }
        }));


        commands.put(new String[] {"dev"}, new Command().addRunner("dev", new Runner<String>() {
            @Override
            public String run(String s) {
                development = true;
                return "running in development mode";
            }

            @Override
            public String explanation() {
                return """
                dev
                runs termail in development mode
                """;
            }
        }));


        commands.put(new String[] {"noui"}, new Command().addRunner("noui", new Runner<String>() {
            @Override
            public String run(String s) {
                Main.ui = false;
                return "running headless";
            }

            @Override
            public String explanation() {
                return """
                noui
                runs termail headless
                """;
            }
        }));


        commands.put(new String[] {"config-path"}, new Command().addRunner("config-path", new Runner<Path>() {
            @Override
            public String run(Path path) {
                if (path == null) {
                    return "can't resolve path";
                }
                Main.configPath = path;
                return "config at: " + path.toString();
            }

            @Override
            public Path parse(String s) {
                try {
                    return Path.of(s.split("=")[1]);
                } catch (IndexOutOfBoundsException e) {
                    return null;
                }
            }

            @Override
            public String explanation() {
                return """
                config-path=your/path/to/your/config.lua
                sets the config path so if you know what you are doing you can put your config anywhere and have the programm work
                """;
            }
        }));


        commands.put(new String[] {"read"}, new Command().launchAfterProtokols(true).addRunner("read", new Runner<String>() {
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
            public String explanation() {
                return """
                read=your@mail.com
                sets the mail you want to retrieve the inbox from
                """;
            }
        }));


        commands.put(new String[] {"sender", "reciever", "subject", "body", "attachment"},
                     new Command()
                         .launchAfterProtokols(true)
                         .addRunner("sender", new Runner<String>() {
                             @Override
                             public String run(String s) {
                                 if (s == null) {
                                     return "no E-Mail specified to send from";
                                 }
                                 builder.setSender(s.toLowerCase());
                                 return "Sender set to: " + s.toLowerCase();
                             }

                             @Override
                             public String explanation() {
                                 return """
                sender=your@email.com
                Specify the E-Mail you want the mail to be sent from.
                The specified E-Mail needs to be in your config.lua!!!
                """;
                             }
                         })
                         .addRunner("reciever", new Runner<String>() {
                             @Override
                             public String run(String s) {
                                 if (s == null) {
                                     return "no reciever specified";
                                 }
                                 builder.setReciever(s.toLowerCase());
                                 return "reciever set to: " + s.toLowerCase();
                             }

                             @Override
                             public String explanation() {
                                 return """
                    reciever=reciever@email.com
                    Specify the E-Mail you want your mail to be sent to.
                    """;
                             }
                         })
                         .addRunner("subject", new Runner<String>() {
                             @Override
                             public String run(String s) {
                                 if (s == null) {
                                     return "no subject specified";
                                 }
                                 builder.setSubject(s);
                                 return "subject set to: " + s;
                             }

                             @Override
                             public String explanation() {
                                 return """
                    subject="your subject"
                    Specify the subject of the mail.
                    """;
                             }
                         })
                         .addRunner("body", new Runner<String>() {
                             @Override
                             public String run(String s) {
                                 if (s == null) {
                                     return "body not specified";
                                 }
                                 builder.setBody(s);
                                 return "body set";
                             }

                             @Override
                             public String explanation() {
                                 return """
                    body="your mail-body"
                    specify your mails body
                    """;
                             }
                         })
                         .addRunner("attachment", new Runner<Path>() {
                             @Override
                             public String run(Path path) {
                                 if (path == null) {
                                     return "No valid path found, attachment not added to mail";
                                 }
                                 builder.addAttachments(path);
                                 return "attachment added: " + path.toString();
                             }

                             @Override
                             public Path parse(String s) {
                                 try {
                                     return Path.of(s.split("=")[1]);
                                 } catch (IndexOutOfBoundsException e) {
                                     return null;
                                 }
                             }

                             @Override
                             public String explanation() {
                                 return """
                    attachment="path/to/your/file"
                    Specify the path for the file you wish to attach to your mail.
                    You can have multiple attachment statements to add multiple files.
                    """;
                             }
                         })
                         .addRunner("html", new Runner<File>() {
                             @Override
                             public String run(File f) {
                                 if (!f.exists()) {
                                     return "html=" + f.getPath() + " was not found";
                                 }
                                 try {
                                     builder.setBody(cfg.getMailInTemplate(builder, f));
                                 } catch (IOException e) {
                                     return "html could not be parsed";
                                 }
                                 return "html set to: " + f.getPath();
                             }

                             @Override
                             public File parse(String s) {
                                 try {
                                     return new File(s.split("=")[1]);
                                 } catch (Exception e) {
                                     return null;
                                 }
                             }

                             @Override
                             public String explanation() {
                                 return """
                    html="path/to/your/template"
                    Specify if and which template you want to use for the E-Mail you send.
                    the last value will be used, and if the template isn't found the mail does not get sent.
                    """;
                             }
                         })
                         .addFinish(() -> {
                             if (!builder.isSendable()) {
                                 return "insufficient specification to send mail: " + builder.getMissingFields();
                             }
                             try {
                                 smtp.sendMail(builder);
                                 builder = new EMail();
                             } catch (Exception e) {
                                 return "failed to send E-Mail: " + e.getMessage();
                             }
                             return "E-Mail sent";
                         }));
    }
}
