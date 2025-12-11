package com.arcs.versant.monitoring;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.UnsupportedEncodingException;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Base64;
import java.util.Date;
import java.util.Properties;
import javax.mail.Message;
import javax.mail.MessagingException;
import javax.mail.Session;
import javax.mail.Transport;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeMessage;

/**
 *
 * @author Anil Puvvada
 */
public final class Utils {

    protected static DateFormat dateFormat = new SimpleDateFormat("yyyy.MM.dd HH:mm");
    protected static String uuid_delimitter = "UUID-bc378b27-b2e8-447d-9db6-700766fc99e5-UUID";
    private final static int OFFSET = 4;

    public static String encrypt(String plain) {
        String reverse = new StringBuffer(Base64.getEncoder().encodeToString(plain.getBytes())).reverse().toString();
        StringBuilder tmp = new StringBuilder();
        for (int i = 0; i < reverse.length(); i++) {
            tmp.append((char) (reverse.charAt(i) + OFFSET));
        }
        return "#!" + tmp.toString();
    }

    public static String decrypt(String secret) {
        if (!secret.startsWith("#!")) {
            return null;
        }
        String secret1 = secret.substring(2, secret.length());
        StringBuilder tmp = new StringBuilder();
        for (int i = 0; i < secret1.length(); i++) {
            tmp.append((char) (secret1.charAt(i) - OFFSET));
        }
        return new String(Base64.getDecoder().decode(new StringBuffer(tmp.toString()).reverse().toString()));
    }

    public static String StackTrace(Exception ex) {
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        ex.printStackTrace(pw);
        return sw.toString();
    }

    public static void sendMail(String ALERT_SMTP_Server,
            String Priority,
            String FromID_eMail,
            String FromID_Name,
            String ToMailIDs,
            String CCMailIDs,
            String Subject,
            String Body_HTML,
            Date sentDate) throws MessagingException, UnsupportedEncodingException {
        
        Properties props = System.getProperties();
        props.put("mail.smtp.host", ALERT_SMTP_Server);

        {
            MimeMessage msg = new MimeMessage(Session.getInstance(props, null));
            msg.addHeader("Content-type", "text/HTML; charset=UTF-8");

            msg.addHeader("X-Priority", Priority);
            if (Priority.equalsIgnoreCase("1")) {
                msg.setHeader("x-msmail-priority", "high");
            } else if (Priority.equalsIgnoreCase("3")) {
                msg.setHeader("x-msmail-priority", "low");
            } else {
                //msg.addHeader("X-Priority", Priority);
            }

            msg.setFrom(new InternetAddress(FromID_eMail, FromID_Name));
            msg.setReplyTo(InternetAddress.parse(FromID_eMail, false));

            msg.setSubject(Subject, "UTF-8");
            msg.setContent(Body_HTML, "text/html");

            msg.setSentDate(sentDate);
            msg.setRecipients(Message.RecipientType.TO, InternetAddress.parse(ToMailIDs, false));
            msg.setRecipients(Message.RecipientType.CC, InternetAddress.parse(CCMailIDs, false));

            Transport.send(msg);
        }
    }
    
    public static void sendMail(String ALERT_SMTP_Server,
            String Priority,
            String FromID_eMail,
            String FromID_Name,
            String ToMailIDs,
            String CCMailIDs,
            String Subject,
            String message,
            Exception e,
            Date sentDate) throws MessagingException, UnsupportedEncodingException {

        Properties props = System.getProperties();
        props.put("mail.smtp.host", ALERT_SMTP_Server);

        {
            MimeMessage msg = new MimeMessage(Session.getInstance(props, null));
            msg.addHeader("Content-type", "text/HTML; charset=UTF-8");

            msg.addHeader("X-Priority", Priority);
            if (Priority.equalsIgnoreCase("1")) {
                msg.setHeader("x-msmail-priority", "high");
            } else if (Priority.equalsIgnoreCase("3")) {
                msg.setHeader("x-msmail-priority", "low");
            } else {
                //msg.addHeader("X-Priority", Priority);
            }

            msg.setFrom(new InternetAddress(FromID_eMail, FromID_Name));
            msg.setReplyTo(InternetAddress.parse(FromID_eMail, false));

            msg.setSubject("ERROR : " + Subject, "UTF-8");
            String Body_HTML = "<html><head><style>table, th, td { border: 1px solid black; border-collapse: collapse; }</style></head><body><h2>Error Details :</h2><br><table>";
            Body_HTML = Body_HTML + "<tr><th>Error Time</th><td>" + sentDate + "</td></tr>";
            Body_HTML = Body_HTML + "<tr><th>Error Message</th><td><pre>" + e.getMessage() + "</pre></td></tr>";
            Body_HTML = Body_HTML + "<tr><th>Message</th><td>" + message + "</td></tr>";
            Body_HTML = Body_HTML + "<tr><th>Error StackTrace</th><td><pre>" + StackTrace(e) + "</pre></td></tr>";
            Body_HTML = Body_HTML + "</table><br>--<br></body></html>";
            
            msg.setContent(Body_HTML, "text/html");

            msg.setSentDate(sentDate);
            msg.setRecipients(Message.RecipientType.TO, InternetAddress.parse(ToMailIDs, false));
            msg.setRecipients(Message.RecipientType.CC, InternetAddress.parse(CCMailIDs, false));

            Transport.send(msg);
        }
    }
}
