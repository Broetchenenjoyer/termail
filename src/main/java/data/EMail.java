package data;

import java.nio.file.Path;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import web.*;

public class EMail {
    private static final Pattern UID_PATTERN = Pattern.compile("\\bUID (\\d+)");
    private static final Pattern TIMEZONE = Pattern.compile("\\s*[+-]\\d{4}\\b.*$");

    private long uid;
    private String sender, reciever, subject, date, dir, body;
    private List<Path> attachments = new ArrayList<>();

    private IMAP imap;

    public EMail(String dir, long uid, String sender, String subject, String date, IMAP imap) {
        this.uid = uid;
        this.sender = sender.substring(Math.max(sender.lastIndexOf('<') + 1, 0), sender.lastIndexOf('>') < 0 ? sender.length() : sender.lastIndexOf('>'));
        this.subject = subject;
        this.date = date;
        this.dir = dir;
        this.imap = imap;
    }

    public EMail(IMAP imap) {
        this.imap = imap;
    }



    public EMail() {}



    public EMail addAttachments(Path path) {
        this.attachments.add(path);
        return this;
    }



    public EMail setDate() {
        return this;
    }



    public EMail setBody(String body) {
        this.body = body;
        return this;
    }



    public EMail setSubject(String subject) {
        this.subject = subject;
        return this;
    }



    public EMail setSender(String sender) {
        this.sender = sender;
        return this;
    }



    public EMail setReciever(String reciever) {
        this.reciever = reciever;
        return this;
    }



    public long getUid() {
        return uid;
    }



    public boolean isSendable() {
        return this.sender != null && this.reciever != null && this.subject != null && this.body != null;
    }



    public String getMissingFields() {
        if (this.isSendable()) {
            return null;
        }

        StringJoiner result = new StringJoiner(",");
        if (this.sender == null) {
            result.add("sender");
        }

        if (this.reciever == null) {
            result.add("reciever");
        }

        if (this.subject == null) {
            result.add("subject");
        }

        if (this.body == null) {
            result.add("body");
        }

        return result.toString();
    }



    public String getDate() {
        return TIMEZONE.matcher(date).replaceFirst("");
    }



    public List<Path> getAttachments() {
        return attachments;
    }



    public String getSender() {
        return sender;
    }



    public String getReciever() {
        return reciever;
    }



    public String getSubject() {
        return subject;
    }



    public String getDirectory() {
        return dir;
    }



    public String getMailBody() {
        if (body == null) {
            try {
                imap.select(dir);
                body = imap.fetchText(uid);
            } catch (Exception e) {
                return "Couldn't retrieve E-Mail-Body: " + e.getMessage();
            }
        }
        return body;
    }



    public Instant getTimestamp() {
        String s = date.replaceAll("\\s*\\(.*\\)\\s*$", "").replaceAll("\\s+", " ").trim();
        try {
            return ZonedDateTime.parse(s, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
        } catch (Exception e) {
            try {
                return java.time.OffsetDateTime.parse(s, DateTimeFormatter.ofPattern("[EEE, ]d MMM yyyy HH:mm[:ss] Z", java.util.Locale.ENGLISH)).toInstant();
            } catch (Exception e2) {
                return Instant.EPOCH;
            }
        }
    }



    public static List<EMail> parse(String dir, List<String> response, IMAP imap) {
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

            result.add(new EMail(dir, uid, from, subject, date, imap));
        }
        return result;
    }



    private static long findUid(String s) {
        Matcher m = UID_PATTERN.matcher(s);
        return m.find() ? Long.parseLong(m.group(1)) : -1;
    }



    @Override
    public String toString() {
        return "UID: " + this.uid + "\nSender: " + this.sender + "\nDate: " + this.date + "\nSubject: " + this.subject + "\nBody: " + this.getMailBody();
    }
}
