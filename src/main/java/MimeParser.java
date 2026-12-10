import java.io.ByteArrayOutputStream;
import java.nio.charset.*;
import java.util.Base64;
import java.util.regex.*;

public class MimeParser {

    /**
     * Liefert HTML, falls vorhanden, sonst Plaintext.
     */
    public static String text(String raw) {
        String[] out = new String[2]; // [0]=html, [1]=plain
        walk(raw, out);
        return out[0] != null ? out[0] : out[1] != null ? out[1]
                                                        : "";
    }



    public static String text(String raw, boolean plainOnly) {
        String[] out = new String[2]; // [0]=html, [1]=plain
        walk(raw, out);
        if (plainOnly) {
            if (out[1] != null)
                return out[1];
            return out[0] != null ? htmlToText(out[0]) : "";
        }
        return out[0] != null ? out[0] : out[1] != null ? out[1] : "";
    }



    private static String htmlToText(String h) {
        h = h.replaceAll("(?is)<(script|style|head)[^>]*>.*?</\\1>", "")
                .replaceAll("(?i)<br\\s*/?>", "\n")
                .replaceAll("(?i)</(p|div|tr|li|h[1-6]|table)>", "\n")
                .replaceAll("(?s)<[^>]+>", "")
                .replace("&nbsp;", " ")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&amp;", "&")
                .replaceAll("[ \t]+\n", "\n")
                .replaceAll("\n{3,}", "\n\n");
        return h.strip();
    }



    private static void walk(String raw, String[] out) {
        int i = raw.indexOf("\r\n\r\n");
        String head = (i < 0 ? raw : raw.substring(0, i)).replaceAll("\r\n[ \t]+", " ");
        String body = i < 0 ? "" : raw.substring(i + 4);

        String ct = header(head, "Content-Type");
        if (ct == null)
            ct = "text/plain";
        String type = ct.split(";")[0].trim().toLowerCase();

        if (type.startsWith("multipart/")) {
            String b = param(ct, "boundary");
            if (b == null)
                return;
            String[] parts = ("\r\n" + body).split("\r\n--" + Pattern.quote(b));
            for (int k = 1; k < parts.length; k++) { // 0 = Preamble
                String p = parts[k];
                if (p.startsWith("--"))
                    break; // Abschluss-Boundary
                walk(p.startsWith("\r\n") ? p.substring(2) : p, out);
            }
            return;
        }

        String disp = header(head, "Content-Disposition");
        if (disp != null && disp.toLowerCase().startsWith("attachment"))
            return;

        boolean html = type.equals("text/html");
        if (!html && !type.equals("text/plain"))
            return;
        if (out[html ? 0 : 1] != null)
            return; // erste Fassung gewinnt

        String cte = header(head, "Content-Transfer-Encoding");
        byte[] data = body.getBytes(StandardCharsets.ISO_8859_1);
        if (cte != null) {
            switch (cte.trim().toLowerCase()) {
            case "base64" -> data = Base64.getMimeDecoder().decode(data);
            case "quoted-printable" -> data = qp(data);
            }
        }

        Charset cs = StandardCharsets.UTF_8;
        String cset = param(ct, "charset");
        try {
            if (cset != null)
                cs = Charset.forName(cset);
        } catch (Exception ignored) {
        }
        out[html ? 0 : 1] = new String(data, cs);
    }



    private static byte[] qp(byte[] in) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (int i = 0; i < in.length; i++) {
            if (in[i] == '=') {
                if (i + 1 < in.length && (in[i + 1] == '\r' || in[i + 1] == '\n')) { // Soft Break
                    i += (in[i + 1] == '\r' && i + 2 < in.length && in[i + 2] == '\n') ? 2 : 1;
                } else if (i + 2 < in.length) {
                    o.write(Integer.parseInt("" + (char)in[i + 1] + (char)in[i + 2], 16));
                    i += 2;
                }
            } else
                o.write(in[i]);
        }
        return o.toByteArray();
    }



    private static String header(String head, String name) {
        Matcher m = Pattern.compile("(?im)^" + name + ":\\s*(.*)$").matcher(head);
        return m.find() ? m.group(1).trim() : null;
    }



    private static String param(String value, String name) {
        Matcher m = Pattern.compile("(?i)" + name + "\\s*=\\s*(?:\"([^\"]*)\"|([^;\\s]+))").matcher(value);
        return m.find() ? (m.group(1) != null ? m.group(1) : m.group(2)) : null;
    }
}
