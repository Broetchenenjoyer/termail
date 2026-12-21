package data;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

public class Credentials {
    public final String MAIL, PW, B64, STARTDIR, SPAMDIR, SPAMACTION;
    private String dateFormat;

    public Credentials(String mail, String pw, String startDir, String spamDir, String spamAction) {

        this.MAIL = mail;
        this.PW = pw;
        this.B64 = Base64.getEncoder().encodeToString(("\0" + mail + "\0" + pw).getBytes(StandardCharsets.UTF_8));
        this.STARTDIR = startDir;
        this.SPAMDIR = spamDir;
        this.SPAMACTION = spamAction;
    }



    public void setDateFormat(String s) {
        dateFormat = s;
    }



    public String getDateFormat() {
        return dateFormat;
    }



    public boolean isBlank() {
        return MAIL.isBlank() || PW.isBlank() || STARTDIR.isBlank() || SPAMDIR.isBlank() || B64.isBlank();
    }
}
