package data;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.regex.Pattern;
import org.luaj.vm2.*;
import org.luaj.vm2.lib.jse.*;
import web.*;

public class Config {

    private static final Globals globals = JsePlatform.standardGlobals();

    private final File config;

    private final HashMap<String, Credentials> credentials = new HashMap<>();
    private final HashMap<String, MailServer> mailServers = new HashMap<>();
    private final HashMap<String, File> templates = new HashMap<>();
    private final HashMap<String, IMAP> imapClients = new HashMap<>();

    private final List<String> spamDomains = new ArrayList<>();
    private final List<String> spamMails = new ArrayList<>();
    private final List<Pattern> spamRegex = new ArrayList<>();
    private String spamDestination = null;

    private boolean linewrap = false;
    private String texteditor = "native";
    private boolean emulateHTMLMails = true;

    public Config(String path) throws IOException {
        config = new File(path);

        if (!config.exists() || Files.size(config.toPath()) < 1) {
            generateConfig(config.toPath());
            throw new RuntimeException("""
                Your .lua config was just generated at: """ + path + """
                Since there are no ways to access any of your E-Mails the programm ends here.
                To use the programm go to the config and define the Mails and corresponding servers
                """);
        }

        globals.loadfile(config.getPath()).call();
        LuaValue cfg = globals.get("config");

        LuaValue mails = cfg.get("mails");
        if (mails.istable()) {
            for (int i = 1; i <= mails.length(); i++) {
                LuaValue login = mails.get(i);
                String template = login.get("template").optjstring(null);
                Credentials c = new Credentials(login.get("mail").tojstring().toLowerCase(), login.get("pw").tojstring(), login.get("starting_folder").optjstring("INBOX"), login.get("spam_folder").optjstring("Spam"), login.get("spam_action").optjstring("hide"));
                c.setDateFormat(login.get("").optjstring("d. MMMM yyyy"));
                if (!c.isBlank()) {
                    if (template != null) {
                        templates.put(login.get("mail").tojstring().toLowerCase(), new File(template));
                    }
                    credentials.put(login.get("mail").tojstring().toLowerCase(), c);
                }
            }
        }
        if (credentials.isEmpty()) {
            throw new RuntimeException("No E-Mails defined. Go to \"" + path + "\" and define the mails and their servers!");
        }

        LuaValue servers = cfg.get("servers");
        if (servers.istable()) {
            for (int i = 1; i <= servers.length(); i++) {
                LuaValue server = servers.get(i);
                LuaValue smtp = server.get("smtp");
                LuaValue imap = server.get("imap");
                MailServer mServer = new MailServer(smtp.get("adr").tojstring().toLowerCase(), smtp.get("port").toint(), imap.get("adr").tojstring(), imap.get("port").toint());
                if (!mServer.isBlank()) {
                    mailServers.put(server.get("mail_domain").tojstring(), mServer);
                }
            }
        }
        if (mailServers.isEmpty()) {
            throw new RuntimeException("No mail-server defined. Go to \"" + path + "\" and define the mail-servers");
        }

        boolean mailMissMatch = false;
        StringJoiner faults = new StringJoiner("\n");
        for (Credentials c : credentials.values()) {
            if (mailServers.get(TLS.getDomain(c.MAIL)) == null) {
                faults.add("No matching mail-servers found for :\"" + c.MAIL + "\"");
                mailMissMatch = true;
            }
        }
        if (mailMissMatch) {
            throw new RuntimeException(faults.toString());
        }

        LuaValue spamfilter = cfg.get("spamfilter");
        if (spamfilter.istable()) {
            mails = spamfilter.get("mails");
            if (mails.istable()) {
                for (int i = 1; i <= mails.length(); i++) {
                    spamMails.add(mails.get(i).tojstring());
                }
            }
            LuaValue domains = spamfilter.get("domains");
            if (domains.istable()) {
                for (int i = 1; i <= domains.length(); i++) {
                    spamDomains.add(domains.get(i).tojstring());
                }
            }
            LuaValue subjects = spamfilter.get("subjects");
            if (subjects.istable()) {
                LuaValue regexs = subjects.get("regex");
                if (regexs.istable()) {
                    for (int i = 1; i <= regexs.length(); i++) {
                        spamRegex.add(Pattern.compile(regexs.get(i).tojstring()));
                    }
                }
            }
        }

        this.texteditor = cfg.get("texteditor").optjstring("native");

        LuaValue text = cfg.get("text");
        if (text.istable()) {
            linewrap = text.get("linewrap").optboolean(false);
            emulateHTMLMails = text.get("emulate_html_mails").optboolean(true);
        }

        for (Map.Entry<String, Credentials> set : credentials.entrySet()) {
            imapClients.put(set.getKey(), new IMAP(set.getValue(), this));
        }
    }



    private boolean isSpamSubject(String subject) {
        for (Pattern p : spamRegex) {
            if (p.matcher(subject).find()) {
                return true;
            }
        }
        return false;
    }



    private boolean isSpamDomain(String sender) {
        for (String s : spamDomains) {
            if (sender.toLowerCase().contains(s.toLowerCase().strip()) && !s.isBlank())
                return true;
        }
        return false;
    }



    private boolean isSpamAddress(String sender) {
        for (String s : spamMails) {
            if (sender.toLowerCase().contains(s.toLowerCase().strip()) && !s.isBlank())
                return true;
        }
        return false;
    }



    public boolean isSpamMail(EMail mail) {
        return isSpamDomain(TLS.getDomain(mail.getSender())) || isSpamAddress(mail.getSender()) || isSpamSubject(mail.getSubject());
    }



    public String getMailInTemplate(EMail mail, File f) throws IOException {
        File template;
        if (f != null) {
            template = f;
        } else if ((template = templates.get(mail.getSender())) == null) {
            return mail.getMailBody();
        }

        return Files.readString(template.toPath())
            .replace("[[from]]", escapeHtml(mail.getSender()))
            .replace("[[date]]", LocalDate.now().format(DateTimeFormatter.ofPattern(this.getCredentials(mail.getSender()).getDateFormat())))
            .replace("[[subject]]", escapeHtml(mail.getSubject()))
            .replace("[[body]]", escapeHtml(mail.getMailBody()).replace("\n", "<br>\n"));
    }



    private static String escapeHtml(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;");
    }



    public Credentials getCredentials(String mail) {
        return credentials.get(mail);
    }



    public MailServer getMailServer(String adr) {
        return mailServers.get(adr);
    }



    public String[] getEmails() {
        return credentials.keySet().toArray(new String[0]);
    }



    public boolean wantsTextWrapped() {
        return linewrap;
    }



    public boolean wantsHTMLMails() {
        return emulateHTMLMails;
    }



    public String getTextEditor() {
        return texteditor;
    }



    public String getSpamDestination() {
        return spamDestination;
    }



    public IMAP getIMAP(String mail) {
        return imapClients.get(mail);
    }



    public void loginAll() throws IOException {
        for (IMAP imap : imapClients.values()) {
            imap.login();
        }
    }



    public void logoutAll() throws IOException {
        for (IMAP imap : imapClients.values()) {
            imap.logout();
        }
    }



    public void generateConfig(Path path) throws IOException {
        Files.createDirectories(path.toAbsolutePath().getParent());
        Files.writeString(path, """
                -- this is an automatically generated config, this config will generate, if you run termail without config.
                -- to be able to use termail you will have to specify atleast one E-Mail and the correspondig password, otherwise it cant do its job and throw an Exception, and I am to lazy to add login.

                config = {
                    mails = {
                        -- you can set your E-Mails and corresponding passwords directly, write a function, or do what ever to retieve them.
                        -- if you want to be save retrieve them from a passwordmanager and dont put them here in PLAIN TEXT!!!
                        {
                            mail = "",
                            pw = "",
                            -- starting_folder = "INBOX",

                            -- spam_folder only works if you set the spam action to move
                            -- spam_folder = "Your Spam Destination",

                            -- keys in the .html: [[from]] [[subhect]] [[body]] [[date]]
                            -- if the keys aren't present, the .html will be sent as is
                            -- template = "path/to/your/template.html",

                            -- Decide what to do with E-Mails that got flaged as SPAM. action are:
                            -- "hide" (doesn't show up in your tui and is the default), 
                            -- "delete" (deletes the mails directly),
                            -- "move destination" (moves the mails to your specified destination)
                            -- "none"
                            -- spam_action = "hide",
                            -- date_format = "d. MMMM yyyy",
                        },
                    },

                    servers = {
                        {
                            -- set the addresses and ports to what your E-Mail provider specified. Also cativate the necessary settings for your account, or the connection can't be established.
                            mail_domain = "",
                            smtp = { adr = "", port = 465 },
                            imap = { adr = "", port = 993 },
                        },
                    },

                    -- everyone has some prefferences to how the text should look
                    text = {
                        linewrap = false,
                        emulate_html_mails = true,
                    },
                    
                    -- this is a spamfilter, it filters spam, because spam exists
                    spamfilter = {
                        -- you can specify a List of E-Mails, to be flagged as Spam, so you don't have to look at them
                        mails = {},
                        -- you can specify entire domains, if you don't like that domain specifically
                        domains = {},
                        subjects = {
                            -- you can also specify regex, for the E-Mail Headers
                            regex = {
                                "(?i)Black Week",
                                "(?i)Black Friday",
                            },
                        },
                   },
                }
                """);
    }
}
