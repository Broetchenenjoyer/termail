package ui;

import java.util.*;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

/** Wandelt HTML in umgebrochene Terminal-Zeilen mit ANSI-Styles um. */
public class HtmlText {
    private static final String RESET = "\033[0m";
    private static final Pattern HTML = Pattern.compile("(?is)<\\s*(html|body|div|p|table|br|span|a|style|!doctype)[\\s>/]");
    private static final Set<String> SKIP = Set.of("script", "style", "head", "title", "meta", "link", "noscript");
    private static final Set<String> BLOCK = Set.of("div", "section", "article", "header", "footer", "nav", "main", "center", "address", "tr", "table", "tbody", "thead", "tfoot", "form", "figure", "dl", "dt", "dd", "fieldset");

    private final int width;
    private final List<String> out = new ArrayList<>();
    private final List<String[]> pieces = new ArrayList<>(); // {style, text}
    private int bold, italic, underline;
    private String prefix = "";
    private String firstPrefix = null;

    public HtmlText(int width) {
        this.width = Math.max(10, width);
    }



    public static boolean looksLikeHtml(String s) {
        return s != null && HTML.matcher(s).find();
    }



    public List<String> render(String html) {
        Document doc = Jsoup.parse(html);
        walk(doc.body());
        flush();
        List<String> res = new ArrayList<>();
        for (String l : out) {
            if (l.isEmpty() && (res.isEmpty() || res.get(res.size() - 1).isEmpty()))
                continue;
            res.add(l);
        }
        while (!res.isEmpty() && res.get(res.size() - 1).isEmpty())
            res.remove(res.size() - 1);
        return res;
    }



    // ---------- DOM ----------

    private void walk(Node n) {
        if (n instanceof TextNode t) {
            addText(t.getWholeText());
            return;
        }
        if (!(n instanceof Element e))
            return;
        String tag = e.normalName();
        if (SKIP.contains(tag))
            return;
        if (e.attr("style").replace(" ", "").toLowerCase().contains("display:none"))
            return;

        switch (tag) {
        case "br" -> br();
        case "hr" -> {
            gap();
            out.add(prefix + "─".repeat(Math.max(1, width - prefix.length())));
            gap();
        }
        case "img" -> {
            String alt = e.attr("alt").strip();
            if (!alt.isEmpty())
                addText("[" + alt + "]");
        }
        case "b", "strong" -> {
            bold++;
            children(e);
            bold--;
        }
        case "i", "em", "cite" -> {
            italic++;
            children(e);
            italic--;
        }
        case "u", "ins" -> {
            underline++;
            children(e);
            underline--;
        }
        case "a" -> link(e);
        case "h1", "h2", "h3", "h4", "h5", "h6" -> {
            gap();
            bold++;
            if (tag.equals("h1"))
                underline++;
            children(e);
            if (tag.equals("h1"))
                underline--;
            bold--;
            gap();
        }
        case "p" -> {
            gap();
            children(e);
            gap();
        }
        case "ul" -> list(e, false);
        case "ol" -> list(e, true);
        case "li" -> item(e, "• ");
        case "blockquote" -> {
            gap();
            String old = prefix;
            prefix += "│ ";
            children(e);
            flush();
            prefix = old;
            gap();
        }
        case "pre" -> {
            gap();
            for (String l : e.wholeText().split("\r?\n", -1))
                out.add(prefix + "\033[2m" + clean(l.replace("\t", "    ")) + RESET);
            gap();
        }
        case "td", "th" -> {
            children(e);
            addText(" ");
        }
        default -> {
            if (BLOCK.contains(tag)) {
                flush();
                children(e);
                flush();
            } else {
                children(e);
            }
        }
        }
    }



    private void children(Element e) {
        for (Node c : e.childNodes())
            walk(c);
    }



    private void link(Element e) {
        String href = e.attr("href").strip();
        underline++;
        children(e);
        underline--;
        String txt = e.text().strip();
        if (href.startsWith("http") && !href.equals(txt) && !txt.contains(href))
            pieces.add(new String[] { "\033[2m", " (" + clean(href) + ")" });
    }



    private void list(Element e, boolean ordered) {
        gap();
        int n = 1;
        for (Element c : e.children()) {
            if (c.normalName().equals("li"))
                item(c, ordered ? (n++) + ". " : "• ");
            else
                walk(c);
        }
        if (prefix.isEmpty())
            gap();
        else
            flush();
    }



    private void item(Element e, String bullet) {
        flush();
        String old = prefix;
        firstPrefix = prefix + bullet;
        prefix = prefix + " ".repeat(bullet.length());
        children(e);
        flush();
        prefix = old;
        firstPrefix = null;
    }



    private void br() {
        boolean hasText = pieces.stream().anyMatch(p -> !p[1].isBlank());
        if (hasText) {
            flush();
        } else {
            pieces.clear();
            if (!out.isEmpty() && !(out.size() >= 2 && out.get(out.size() - 1).isEmpty() && out.get(out.size() - 2).isEmpty()))
                out.add("");
        }
    }



    private void gap() {
        flush();
        if (!out.isEmpty() && !out.get(out.size() - 1).isEmpty())
            out.add("");
    }



    // ---------- Text ----------

    private static String clean(String s) {
        return s.replace('\u00a0', ' ').replaceAll("[\\u00AD\\u034F\\u200B-\\u200F\\u2028-\\u202F\\u2060\\uFEFF]", "").replaceAll("[\\x{10000}-\\x{10FFFF}]", " ").replaceAll("[\\p{Cc}&&[^\\s]]", "");
    }



    private String style() {
        if (bold + italic + underline == 0)
            return "";
        return "\033[0" + (bold > 0 ? ";1" : "") + (italic > 0 ? ";3" : "") + (underline > 0 ? ";4" : "") + "m";
    }



    private void addText(String raw) {
        String t = clean(raw).replaceAll("\\s+", " ");
        if (!t.isEmpty())
            pieces.add(new String[] { style(), t });
    }



    private static void emit(StringBuilder line, String style, String word) {
        if (!style.isEmpty())
            line.append(style);
        else if (line.indexOf("\033") >= 0)
            line.append(RESET);
        line.append(word);
    }



    private static String close(StringBuilder line) {
        return line.indexOf("\033") >= 0 ? line.append(RESET).toString() : line.toString();
    }



    private void flush() {
        if (pieces.isEmpty())
            return;
        int avail = Math.max(10, width - prefix.length());
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        int vis = 0;
        boolean pending = false;

        for (String[] p : pieces) {
            String t = p[1];
            if (t.startsWith(" "))
                pending = true;
            String trimmed = t.strip();
            if (!trimmed.isEmpty()) {
                boolean firstWord = true;
                for (String word : trimmed.split(" ")) {
                    if (!firstWord)
                        pending = true;
                    firstWord = false;
                    while (word.length() > avail) {
                        if (vis > 0) {
                            lines.add(close(line));
                            line = new StringBuilder();
                            vis = 0;
                        }
                        emit(line, p[0], word.substring(0, avail));
                        lines.add(close(line));
                        line = new StringBuilder();
                        word = word.substring(avail);
                        pending = false;
                    }
                    int need = vis + (pending && vis > 0 ? 1 : 0) + word.length();
                    if (need > avail && vis > 0) {
                        lines.add(close(line));
                        line = new StringBuilder();
                        vis = 0;
                    }
                    if (pending && vis > 0) {
                        line.append(' ');
                        vis++;
                    }
                    emit(line, p[0], word);
                    vis += word.length();
                    pending = false;
                }
            }
            if (t.endsWith(" "))
                pending = true;
        }
        if (vis > 0)
            lines.add(close(line));
        pieces.clear();

        for (int i = 0; i < lines.size(); i++)
            out.add((i == 0 && firstPrefix != null ? firstPrefix : prefix) + lines.get(i));
        if (!lines.isEmpty())
            firstPrefix = null;
    }
}
