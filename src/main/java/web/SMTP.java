package web;

import java.io.*;
import java.net.InetAddress;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import data.*;

public class SMTP extends TLS {

    private final Config cfg;

    public SMTP(Config cfg) {
        this.cfg = cfg;
    }

    public String[] read() throws IOException {
        ArrayList<String> lines = new ArrayList<>();
        String line = "";
        do {
            line = reader.readLine();
            if (line == null)
                throw new IOException("Connection to server closed");
            lines.add(line);
        } while (line.length() > 3 && line.charAt(3) == '-');
        return lines.toArray(new String[0]);
    }



    public void send(String cmd) throws IOException {
        writer.write(cmd + "\r\n");
        writer.flush();
    }



    public void auth(Credentials credential) throws IOException {
        if (credential == null) {
            throw new NullPointerException("Credential for this E-Mail Address not found");
        }
        send("EHLO " + heloName());

        // Liest auch ein evtl. noch ungelesenes 220-Banner mit, bis die EHLO-Antwort (250) kommt
        String[] reply;
        String last;
        do {
            reply = read();
            for (String s : reply)
                System.out.println("S: " + s);
            last = reply[reply.length - 1];
            if (last.startsWith("4") || last.startsWith("5"))
                throw new IOException("EHLO rejected: " + last);
        } while (!last.startsWith("250 ") && !last.equals("250"));

        send("AUTH PLAIN " + credential.B64);
        expect(235); // 235 = Authentication successful
    }



    public void sendMail(EMail mail) throws IOException {
        checkAddress(mail.getSender());
        checkAddress(mail.getReciever());

        // Anhänge vor dem Verbindungsaufbau einlesen: fehlende/unlesbare Datei bricht ab, bevor DATA läuft
        List<Path> paths = mail.getAttachments() == null ? List.of() : mail.getAttachments();
        List<byte[]> contents = new ArrayList<>();
        for (Path p : paths)
            contents.add(Files.readAllBytes(p));

        try {
            connect(cfg.getMailServer(getDomain(mail.getSender())).SMTP, cfg.getMailServer(getDomain(mail.getSender())).SMTPPORT);
            auth(cfg.getCredentials(mail.getSender()));

            String body = cfg.getMailInTemplate(mail, null);
            String encSubject = "=?UTF-8?B?" + Base64.getEncoder().encodeToString(mail.getSubject().getBytes(StandardCharsets.UTF_8)) + "?=";
            send("MAIL FROM:<" + mail.getSender() + ">");
            expect(250);
            send("RCPT TO:<" + mail.getReciever() + ">");
            expect(250);
            send("DATA");
            expect(354);

            send("From: " + mail.getSender());
            send("To: " + mail.getReciever());
            send("Subject: " + encSubject);
            send("Date: " + java.time.ZonedDateTime.now().format(java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME));
            send("Message-ID: <" + java.util.UUID.randomUUID() + "@" + getDomain(mail.getSender()) + ">");
            send("MIME-Version: 1.0");

            if (paths.isEmpty()) {
                sendTextPart(body);
            } else {
                String boundary = "----=_Part_" + java.util.UUID.randomUUID();
                send("Content-Type: multipart/mixed; boundary=\"" + boundary + "\"");
                send("");
                send("--" + boundary);
                sendTextPart(body);
                for (int i = 0; i < paths.size(); i++) {
                    send("--" + boundary);
                    sendAttachment(paths.get(i), contents.get(i));
                }
                send("--" + boundary + "--");
            }

            send(".");
            expect(250);

            send("QUIT");
            expect(221);
        } finally {
            closeQuietly();
        }
    }



    /**
     * Sendet Part-Header, Leerzeile und den kodierten Text.
     */
    private void sendTextPart(String body) throws IOException {
        boolean ascii = body.chars().allMatch(c -> c < 128);
        send("Content-Type: " + MimeParser.sniffType(body) + "; charset=" + (ascii ? "us-ascii" : "UTF-8"));
        send("Content-Transfer-Encoding: " + (ascii ? "7bit" : "base64"));
        send("");

        if (ascii) {
            for (String line : body.split("\\R", -1))
                send(line.startsWith(".") ? "." + line : line); // Dot-Stuffing
        } else {
            sendBase64(body.getBytes(StandardCharsets.UTF_8));
        }
    }



    private void sendAttachment(Path file, byte[] data) throws IOException {
        String name = file.getFileName().toString();
        String type = Files.probeContentType(file);
        if (type == null)
            type = "application/octet-stream";

        // ASCII-Fallback für filename, UTF-8-Name zusätzlich nach RFC 2231
        String asciiName = name.replaceAll("[^\\x20-\\x7E]", "_").replace("\"", "'").replace("\\", "_");
        String disp = "attachment; filename=\"" + asciiName + "\"";
        if (!asciiName.equals(name))
            disp += "; filename*=UTF-8''" + URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20");

        send("Content-Type: " + type + "; name=\"" + asciiName + "\"");
        send("Content-Transfer-Encoding: base64");
        send("Content-Disposition: " + disp);
        send("");
        sendBase64(data);
    }



    private void sendBase64(byte[] data) throws IOException {
        String b64 = Base64.getMimeEncoder(76, new byte[] {'\r', '\n'}).encodeToString(data);
        if (b64.isEmpty()) {
            send("");
            return;
        }
        for (String line : b64.split("\r\n"))
            send(line); // Base64 enthält keinen Punkt, kein Dot-Stuffing nötig
    }



    private void expect(int code) throws IOException {
        String[] reply = read();
        for (String s : reply)
            System.out.println("S: " + s);
        String last = reply[reply.length - 1];
        if (!last.startsWith(code + " ") && !last.equals(String.valueOf(code))) {
            throw new IOException("Unexpected reply (Expected:" + code + "): " + last);
        }
    }



    /**
     * Verhindert Header-/Befehls-Injection über CR/LF und Klammern.
     */
    private static void checkAddress(String addr) {
        if (addr == null || addr.isBlank() || addr.matches("(?s).*[\\r\\n<>].*"))
            throw new IllegalArgumentException("Invalid address: " + addr);
    }



    private static String heloName() {
        try {
            String h = InetAddress.getLocalHost().getHostName();
            if (h != null && !h.isBlank())
                return h;
        } catch (IOException ignored) {
        }
        return "localhost";
    }



    private void closeQuietly() {
        try {
            if (writer != null)
                writer.close();
        } catch (IOException ignored) {
        }
        try {
            if (reader != null)
                reader.close();
        } catch (IOException ignored) {
        }
    }

    @Override
    public boolean expectedGreeting(String greeting) {
        return greeting != null && greeting.startsWith("220");
    }
}
