package ui;

import data.*;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.IntConsumer;
import java.util.regex.*;
import org.jline.keymap.BindingReader;
import org.jline.keymap.KeyMap;
import org.jline.terminal.Attributes;
import org.jline.terminal.Terminal;
import org.jline.terminal.Terminal.Signal;
import org.jline.terminal.TerminalBuilder;
import org.jline.utils.InfoCmp.Capability;
import web.*;

public class Tui {
    private enum Op { UP, DOWN, LEFT, RIGHT, PGUP, PGDN, TAB, ENTER, DELETE, ESC, QUIT, YES, NO, NONE }
    private enum Focus { ACCOUNTS, FOLDERS, LIST, DETAIL }

    private static final int PAGE = 32;
    private static final int ITEM_H = 4; // Zeilen pro Mail: Datum, Absender, Betreff, Leerzeile
    private static final String REV = "\033[7m";
    private static final String BOLD = "\033[1m";
    private static final String RESET = "\033[0m";
    private static final Pattern URL = Pattern.compile("https?://[^\\s<>\"]*[^\\s<>\".,;:!?)\\]]");

    private final Config cfg;
    private Terminal term;

    private final List<String> emails;
    private List<String> folders = new ArrayList<>();
    private List<EMail> mails = new ArrayList<>();
    private int accIdx = 0, dirIdx = 0, sel = 0, top = 0, detailScroll = 0;
    private String mailBody = "";
    private Focus focus = Focus.LIST;
    private boolean open = false; // Dropdown offen
    private int ddSel = 0, ddTop = 0;
    private boolean running = true;

    // Confirmation Dialog
    private String confirmPrompt;   // != null => Dialog aktiv
    private boolean confirmYes;     // aktuelle Auswahl
    private Runnable confirmAction; // wird bei "yes" ausgeführt

    public Tui(Config cfg) throws Exception {
        this.cfg = cfg;
        this.emails = new ArrayList<>(Arrays.asList(cfg.getEmails()));

        term = TerminalBuilder.builder().system(true).build();
        Attributes prev = term.enterRawMode();
        term.writer().print("\033[?1049h\033[?25l");
        term.writer().flush();
        try {
            selectEmailAdr();
            term.handle(Signal.WINCH, s -> render());
            render();

            KeyMap<Op> keys = buildKeys();
            BindingReader reader = new BindingReader(term.reader());
            Op op;
            while (running && (op = reader.readBinding(keys)) != null) {
                handle(op);
                render();
            }
        } finally {
            term.writer().print("\033[?25h\033[?1049l");
            term.writer().flush();
            term.setAttributes(prev);
            term.close();
        }
    }



    private KeyMap<Op> buildKeys() {
        KeyMap<Op> km = new KeyMap<>();
        bind(km, Op.UP, Capability.key_up, "\033[A", "\033OA");
        bind(km, Op.DOWN, Capability.key_down, "\033[B", "\033OB");
        bind(km, Op.LEFT, Capability.key_left, "\033[D", "\033OD");
        bind(km, Op.RIGHT, Capability.key_right, "\033[C", "\033OC");
        bind(km, Op.PGUP, Capability.key_ppage, "\033[5~");
        bind(km, Op.PGDN, Capability.key_npage, "\033[6~");
        bind(km, Op.DELETE, Capability.key_dc, "\033[3~");
        km.bind(Op.TAB, "\t");
        km.bind(Op.ENTER, "\r", "\n");
        km.bind(Op.ESC, KeyMap.esc());
        km.bind(Op.QUIT, KeyMap.ctrl('C'));
        km.bind(Op.YES, "y", "Y");
        km.bind(Op.NO, "n", "N");
        km.setNomatch(Op.NONE);
        km.setAmbiguousTimeout(100);
        return km;
    }



    private void bind(KeyMap<Op> km, Op op, Capability cap, String... extra) {
        String k = KeyMap.key(term, cap);
        if (k != null)
            km.bind(op, k);
        for (String e : extra)
            km.bind(op, e);
    }



    // ---------- Logik ----------

    private synchronized void handle(Op op) {
        if (op == Op.QUIT) {
            running = false;
            return;
        }

        if (confirmPrompt != null) {
            confirmKey(op);
            return;
        }

        switch (focus) {
        case ACCOUNTS -> {
            if (open) {
                dropdownKey(op, emails.size(), this::changeAccount);
            } else {
                switch (op) {
                case ENTER, DOWN -> openDropdown(accIdx);
                case RIGHT -> focus = Focus.FOLDERS;
                case TAB -> focus = Focus.LIST;
                case ESC -> running = false;
                default -> {
                }
                }
            }
        }

        case FOLDERS -> {
            if (open) {
                dropdownKey(op, folders.size(), this::changeDir);
            } else {
                switch (op) {
                case ENTER, DOWN -> openDropdown(dirIdx);
                case LEFT -> focus = Focus.ACCOUNTS;
                case TAB -> focus = Focus.LIST;
                case ESC -> running = false;
                default -> {
                }
                }
            }
        }

        case LIST -> {
            switch (op) {
            case UP -> sel = Math.max(0, sel - 1);
            case DOWN -> sel = Math.max(0, Math.min(mails.size() - 1, sel + 1));
            case PGUP -> sel = Math.max(0, sel - 10);
            case PGDN -> sel = Math.max(0, Math.min(mails.size() - 1, sel + 10));
            case ENTER -> readMail();
            case DELETE -> deleteMail();
            case TAB -> focus = Focus.ACCOUNTS;
            case ESC -> running = false;
            default -> {
            }
            }
        }

        case DETAIL -> {
            switch (op) {
            case UP -> detailScroll = Math.max(0, detailScroll - 1);
            case DOWN -> detailScroll++;
            case PGUP -> detailScroll = Math.max(0, detailScroll - 10);
            case PGDN -> detailScroll += 10;
            case ESC -> focus = Focus.LIST;
            default -> {
            }
            }
        }
        }
    }



    // ---------- Confirmation Dialog ----------

    /** Öffnet einen Bestätigungsdialog. Bei "yes" wird onYes ausgeführt. Default: no. */
    private void confirm(String prompt, Runnable onYes) {
        confirmPrompt = oneLine(prompt);
        confirmYes = false;
        confirmAction = onYes;
    }



    private void confirmKey(Op op) {
        switch (op) {
        case LEFT -> confirmYes = true;
        case RIGHT -> confirmYes = false;
        case TAB -> confirmYes = !confirmYes;
        case YES -> finishConfirm(true);
        case NO, ESC -> finishConfirm(false);
        case ENTER -> finishConfirm(confirmYes);
        default -> {
        }
        }
    }



    private void finishConfirm(boolean yes) {
        Runnable a = confirmAction;
        confirmPrompt = null;
        confirmAction = null;
        if (yes && a != null)
            a.run();
    }



    private String confirmBox(int w, int h) {
        String yes = "[yes]", no = "[no]";
        int btnLen = yes.length() + 3 + no.length();
        String prompt = confirmPrompt.length() > w - 6 ? confirmPrompt.substring(0, Math.max(0, w - 6)) : confirmPrompt;
        int inner = Math.max(prompt.length(), btnLen) + 2;
        int x = Math.max(1, (w - inner - 2) / 2 + 1);
        int y = Math.max(1, (h - 5) / 2 + 1);

        String btns = (confirmYes ? REV + yes + RESET : yes) + "   " + (confirmYes ? no : REV + no + RESET);

        StringBuilder b = new StringBuilder();
        b.append(at(y, x)).append("┌").append("─".repeat(inner)).append("┐");
        b.append(at(y + 1, x)).append("│").append(center(prompt, prompt.length(), inner)).append("│");
        b.append(at(y + 2, x)).append("│").append(" ".repeat(inner)).append("│");
        b.append(at(y + 3, x)).append("│").append(center(btns, btnLen, inner)).append("│");
        b.append(at(y + 4, x)).append("└").append("─".repeat(inner)).append("┘").append(RESET);
        return b.toString();
    }



    /** Zentriert s; visLen = sichtbare Länge (ohne ANSI). */
    private static String center(String s, int visLen, int w) {
        int pad = Math.max(0, w - visLen);
        return " ".repeat(pad / 2) + s + " ".repeat(pad - pad / 2);
    }



    // ---------- Dropdown / Navigation ----------

    private void openDropdown(int current) {
        open = true;
        ddSel = Math.max(0, current);
        ddTop = 0;
    }



    private void dropdownKey(Op op, int size, IntConsumer apply) {
        switch (op) {
        case UP -> ddSel = Math.max(0, ddSel - 1);
        case DOWN -> ddSel = Math.max(0, Math.min(size - 1, ddSel + 1));
        case ENTER -> {
            open = false;
            apply.accept(ddSel);
        }
        case ESC, TAB, LEFT, RIGHT -> open = false;
        default -> {
        }
        }
    }



    private void changeAccount(int idx) {
        if (idx < 0 || idx >= emails.size() || idx == accIdx)
            return;
        accIdx = idx;
        selectEmailAdr();
    }



    private void changeDir(int idx) {
        if (idx < 0 || idx >= folders.size() || idx == dirIdx)
            return;
        dirIdx = idx;
        loadMails();
    }



    private void selectEmailAdr() {
        try {
            folders = new ArrayList<>(cfg.getIMAP(emails.get(accIdx)).getFolders());
            dirIdx = Math.max(0, folders.indexOf(cfg.getCredentials(emails.get(accIdx)).STARTDIR));
        } catch (Exception e) {
            folders = new ArrayList<>();
            dirIdx = 0;
            setError(e);
            return;
        }
        loadMails();
    }



    private void loadMails() {
        mailBody = "";
        sel = 0;
        top = 0;
        detailScroll = 0;
        try {
            mails = new ArrayList<>(cfg.getIMAP(emails.get(accIdx)).getMails(folders.get(dirIdx), 0, PAGE));
            mails.sort(Comparator.comparing(Tui::timestamp).reversed());
        } catch (Exception e) {
            mails = new ArrayList<>();
            setError(e);
        }
    }



    private void readMail() {
        if (mails.isEmpty())
            return;
        try {
            mailBody = mails.get(sel).getMailBody();
        } catch (Exception e) {
            setError(e);
        }
        detailScroll = 0;
        focus = Focus.DETAIL;
    }



    private void deleteMail() {
        if (mails.isEmpty())
            return;
        confirm("Mail wirklich löschen?", this::doDeleteMail);
    }



    private void doDeleteMail() {
        try {
            EMail m = mails.get(sel);
            IMAP imap = cfg.getIMAP(emails.get(accIdx));
            imap.select(m.getDirectory());
            imap.delete(m.getUid());
            mails.remove(m);
            sel = Math.max(0, Math.min(sel, mails.size() - 1));
            mailBody = "";
        } catch (Exception e) {
            setError(e);
        }
    }



    private void setError(Exception e) {
        mailBody = "Fehler: " + e.getMessage();
    }



    // ---------- Text ----------

    private static String sanitize(String s) {
        return s.replace("\r\n", "\n").replace('\r', '\n').replace("\t", "    ").replaceAll("[\\p{Cc}&&[^\n]]", "").replaceAll("[\\u200B-\\u200F\\u2028-\\u202F\\u2060\\uFEFF]", "").replaceAll("[\\x{10000}-\\x{10FFFF}]", " ");
    }



    private String cacheBody;
    private int cacheW;
    private List<String> cacheLines;



    private List<String> htmlLines(String text, int w) {
        if (text == cacheBody && w == cacheW)
            return cacheLines;
        cacheLines = new HtmlText(w).render(text);
        cacheBody = text;
        cacheW = w;
        return cacheLines;
    }



    private List<String> wrap(String text, int w) {
        if (HtmlText.looksLikeHtml(text))
            return htmlLines(text, w);
        List<String> out = new ArrayList<>();
        w = Math.max(10, w);
        for (String line : sanitize(text).split("\n", -1)) {
            List<int[]> urls = new ArrayList<>();
            Matcher m = URL.matcher(line);
            while (m.find())
                urls.add(new int[] { m.start(), m.end() });

            int off = 0; // Start des aktuellen Abschnitts in line
            String rest = line;
            if (cfg.wantsTextWrapped()) {
                while (rest.length() > w) {
                    int cut = rest.lastIndexOf(' ', w);
                    if (cut <= 0)
                        cut = w;
                    out.add(link(line, off, off + cut, urls));
                    String next = rest.substring(cut);
                    String stripped = next.stripLeading();
                    off += cut + (next.length() - stripped.length());
                    rest = stripped;
                }
            }
            out.add(link(line, off, line.length(), urls));
        }
        return out;
    }



    /** Gibt line[s,e) zurück; URL-Anteile darin werden als OSC-8-Link mit der vollen URL markiert. */
    private static String link(String line, int s, int e, List<int[]> urls) {
        StringBuilder b = new StringBuilder();
        int pos = s;
        for (int[] u : urls) {
            int a = Math.max(u[0], s), z = Math.min(u[1], e);
            if (a >= z)
                continue;
            String url = line.substring(u[0], u[1]);
            b.append(line, pos, a);
            b.append("\033]8;id=").append(Integer.toHexString(url.hashCode())).append(';').append(url).append("\033\\");
            b.append(line, a, z);
            b.append("\033]8;;\033\\");
            pos = z;
        }
        return b.append(line, pos, e).toString();
    }



    /** Wie fit(), zählt aber ANSI-Sequenzen nicht als sichtbare Zeichen. */
    private static String fitAnsi(String s, int w) {
        if (w <= 0)
            return "";
        StringBuilder b = new StringBuilder();
        int vis = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\033') {
                int j;
                if (i + 1 < s.length() && s.charAt(i + 1) == ']') {
                    j = s.indexOf("\033\\", i);
                    if (j < 0)
                        break;
                    j++; // letztes Zeichen der Sequenz ('\\')
                } else {
                    j = s.indexOf('m', i);
                    if (j < 0)
                        break;
                }
                b.append(s, i, j + 1);
                i = j;
            } else if (vis < w) {
                b.append(c);
                vis++;
            }
        }
        b.append(RESET).append(" ".repeat(w - vis));
        return b.toString();
    }



    private static String fit(String s, int w) {
        if (w <= 0)
            return "";
        if (s.length() > w)
            return s.substring(0, w);
        return s + " ".repeat(w - s.length());
    }



    // ---------- Rendering ----------

    private synchronized void render() {
        int w = term.getWidth(), h = term.getHeight();
        int lw = Math.max(20, w / 4);
        int rw = Math.max(0, w - lw - 4);
        int rows = Math.max(0, h - 2);

        // Header
        String acc = emails.isEmpty() ? "" : emails.get(accIdx);
        String dir = folders.isEmpty() ? "" : folders.get(dirIdx);
        String arrowL = open && focus == Focus.ACCOUNTS ? "▴ " : "▾ ";
        String arrowR = open && focus == Focus.FOLDERS ? "▴ " : "▾ ";
        String left0 = style(fit(arrowL + acc, lw), focus == Focus.ACCOUNTS);
        String right0 = style(fit(arrowR + dir, rw), focus == Focus.FOLDERS);

        // Liste scrollen
        int visible = Math.max(1, rows / ITEM_H);
        if (sel < top)
            top = sel;
        if (sel >= top + visible)
            top = sel - visible + 1;

        // Detail
        List<String> lines = wrap(mailBody, rw - 1);
        detailScroll = Math.max(0, Math.min(detailScroll, Math.max(0, lines.size() - rows)));

        StringBuilder sb = new StringBuilder("\033[H");
        sb.append(row(0, " " + left0 + " │ " + right0));
        sb.append(row(1, "─" + "─".repeat(lw) + "─┼─" + "─".repeat(rw)));
        for (int i = 0; i < rows; i++) {
            int mi = top + i / ITEM_H;
            String l = fit("", lw);
            if (mi < mails.size()) {
                l = fit(label(mails.get(mi))[i % ITEM_H], lw);
                if (mi == sel && i % ITEM_H != ITEM_H - 1)
                    l = (focus == Focus.LIST ? REV : BOLD) + l + RESET;
            }
            int di = detailScroll + i;
            String r = fitAnsi(di < lines.size() ? lines.get(di) : "", rw);
            sb.append(row(i + 2, " " + l + " │ " + r));
        }
        if (open) {
            boolean acc2 = focus == Focus.ACCOUNTS;
            sb.append(dropdown(acc2 ? emails : folders, acc2 ? 2 : lw + 5, acc2 ? lw : rw, rows));
        }
        if (confirmPrompt != null)
            sb.append(confirmBox(w, h));
        term.writer().print(sb);
        term.writer().flush();
    }



    private String dropdown(List<String> items, int x, int width, int rows) {
        int n = Math.min(items.size(), Math.max(1, rows - 2));
        if (ddSel < ddTop)
            ddTop = ddSel;
        if (ddSel >= ddTop + n)
            ddTop = ddSel - n + 1;
        int inner = Math.max(0, width - 2);
        StringBuilder b = new StringBuilder();
        b.append(at(3, x)).append("┌").append("─".repeat(inner)).append("┐");
        for (int i = 0; i < n; i++) {
            int idx = ddTop + i;
            String t = fit(items.get(idx), inner);
            if (idx == ddSel)
                t = REV + t + RESET;
            b.append(at(4 + i, x)).append("│").append(t).append("│");
        }
        b.append(at(4 + n, x)).append("└").append("─".repeat(inner)).append("┘").append(RESET);
        return b.toString();
    }



    private static String at(int y, int x) {
        return "\033[" + y + ";" + x + "H";
    }



    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd.MM.yy HH:mm").withZone(ZoneId.systemDefault());



    private static Instant timestamp(EMail m) {
        try {
            return m.getTimestamp();
        } catch (Exception e) {
            return Instant.EPOCH;
        }
    }



    private static String[] label(EMail m) {
        Instant ts = timestamp(m);
        String date = ts.equals(Instant.EPOCH) ? "??.??.?? ??:??" : DATE_FMT.format(ts);
        String sender = m.getSender() == null ? "" : m.getSender();
        String subject = m.getSubject() == null ? "" : m.getSubject();
        return new String[] { oneLine(date), oneLine(sender), oneLine(subject), "" };
    }



    private static String oneLine(String s) {
        return sanitize(s).replace("\n", " ");
    }



    private static String style(String s, boolean active) {
        return active ? REV + s + RESET : s;
    }



    private static String row(int y, String content) {
        return "\033[" + (y + 1) + ";1H" + content + RESET + "\033[K";
    }
}
