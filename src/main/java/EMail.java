import java.io.IOException;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class EMail {
    private static final Pattern UID_PATTERN = Pattern.compile("\\bUID (\\d+)");
    private static final Pattern TIMEZONE = Pattern.compile("\\s*[+-]\\d{4}\\b.*$");

    public final long UID;
    public final String SENDER, SUBJECT, DATE, DIR;

    public final Instant TIMESTAMP;

    private final boolean spam;

    private final IMAP imap;
    private final Config cfg;
    private Boolean isHtml = null;

    public EMail(String dir, long uid, String sender, String subject, String date, Config cfg, IMAP imap) {
        this.UID = uid;
        this.SENDER = sender.substring(Math.max(sender.lastIndexOf('<') + 1, 0), sender.lastIndexOf('>') < 0 ? sender.length() : sender.lastIndexOf('>'));
        this.SUBJECT = subject;
        this.DATE = TIMEZONE.matcher(date).replaceFirst("");
        this.TIMESTAMP = parseDate(date);
        this.DIR = dir;
        this.spam = cfg.isSpamDomain(TLS.getDomain(sender)) || cfg.isSpamAddress(sender) || cfg.isSpamSubject(subject);
        this.imap = imap;
        this.cfg = cfg;
    }



    public boolean isSpam() {
        return spam;
    }



    public boolean isHtml() {
        return isHtml;
    }



    public void print() {
        System.out.println("UID: " + this.UID);
        System.out.println("Sender: " + this.SENDER);
        System.out.println("Date: " + this.DATE);
        System.out.println("Subject: " + this.SUBJECT);
        System.out.println("Body: " + this.getMailBodyFormated());
    }



    public String getMailBody() {
        try {
            try {
                imap.select(DIR);
                return imap.fetchText(UID);
            } finally {
                try {
                } catch (Exception ignored) {
                }
            }
        } catch (Exception e) {
            return "Couldn't retrieve E-Mail-Body: " + e.getMessage();
        }
    }



    public String getMailBodyFormated() {
        try {
            if (isHtml == null)
                isHtml = imap.isBodyStructure(this.UID, "TEXT", "HTML");
        } catch (IOException e) {
        }
        return getMailBody().replaceAll("(?:\\r?\\n){" + (cfg.getMaxLineBreakCount() + 1) + ",}", "\n".repeat(cfg.getMaxLineBreakCount()));
    }



    private static Instant parseDate(String raw) {
        String s = raw.replaceAll("\\s*\\(.*\\)\\s*$", "").replaceAll("\\s+", " ").trim();
        try {
            return ZonedDateTime.parse(s, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
        } catch (Exception e) {
            try {
                return java.time.OffsetDateTime
                    .parse(s, DateTimeFormatter.ofPattern("[EEE, ]d MMM yyyy HH:mm[:ss] Z", java.util.Locale.ENGLISH))
                    .toInstant();
            } catch (Exception e2) {
                return Instant.EPOCH;
            }
        }
    }



    public static List<EMail> parse(String dir, List<String> response, Config cfg, IMAP imap) {
        List<EMail> result = new ArrayList<>();

        for (String element : response) {
            if (!element.startsWith("* "))
                continue;

            int headerStart = element.indexOf("\r\n");
            int tailStart = element.lastIndexOf("\r\n");
            if (headerStart < 0)
                continue;

            String firstLine = element.substring(0, headerStart);
            String tail = element.substring(tailStart + 2);
            long uid = findUid(firstLine);
            if (uid < 0)
                uid = findUid(tail);
            if (uid < 0)
                continue;

            String headers = element.substring(headerStart + 2, tailStart + 2).replaceAll("\r\n[ \t]+", " ");

            String from = "", subject = "", date = "";
            for (String line : headers.split("\r\n")) {
                int colon = line.indexOf(':');
                if (colon < 0)
                    continue;

                String name = line.substring(0, colon).trim();
                String value = line.substring(colon + 1).trim();

                if (name.equalsIgnoreCase("From"))
                    from = value;
                else if (name.equalsIgnoreCase("Subject"))
                    subject = IMAP.decode(value);
                else if (name.equalsIgnoreCase("Date"))
                    date = value;
            }

            result.add(new EMail(dir, uid, from, subject, date, cfg, imap));
        }
        return result;
    }



    private static long findUid(String s) {
        Matcher m = UID_PATTERN.matcher(s);
        return m.find() ? Long.parseLong(m.group(1)) : -1;
    }
}
