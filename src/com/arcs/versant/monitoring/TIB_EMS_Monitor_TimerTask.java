package com.arcs.versant.monitoring;

import com.tibco.tibjms.admin.QueueInfo;
import com.tibco.tibjms.admin.TibjmsAdmin;
import com.tibco.tibjms.admin.TibjmsAdminException;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.util.Date;
import java.util.Properties;
import java.util.TimerTask;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.mail.MessagingException;

/**
 *
 * @author Anil Puvvada
 */
public class TIB_EMS_Monitor_TimerTask extends TimerTask {

    private final String PropFilePath;

    public TIB_EMS_Monitor_TimerTask(String PropFilePath) {
        this.PropFilePath = PropFilePath;
    }
    
    @Override
    public void run() {
        Date date = new Date();
        
        Properties props;
        try {
            props = new Properties();
            props.load(new FileInputStream(PropFilePath));
        } catch (IOException ex) {
            Logger.getLogger(TIB_EMS_Monitor_TimerTask.class.getName()).log(Level.SEVERE, null, ex);
            return;
        }

        String SMTPServer = props.getProperty("ALERT.SMTP.Server");
        String FROMName = props.getProperty("ALERT.SMTP.Server");
        String Source_EMS_User = props.getProperty("EMS.User");
        String Source_EMS_PWD;
        try {
            Source_EMS_PWD = new String(Utils.decrypt(props.getProperty("EMS.Secret")));
        } catch (Exception ex) {
            Logger.getLogger(TIB_EMS_Monitor_TimerTask.class.getName()).log(Level.SEVERE, null, ex);
            try {
                Utils.sendMail(SMTPServer, "1", props.getProperty("ALERT.MAIL.FROM.MailID"), props.getProperty("ALERT.MAIL.FROM.Name"),
                        props.getProperty("ALERT.MAIL.TO.MailID"), props.getProperty("ALERT.MAIL.CC.MailID"),
                        props.getProperty("ALERT.MAIL.Subject").replaceFirst("<<DateTime in 'YYYY.MM.DD HH:mm' format>>", Utils.dateFormat.format(new Date())),
                        "Error Decrypting the EMS Password. Quitting.", ex, date);
            } catch (MessagingException | UnsupportedEncodingException ex1) {
                Logger.getLogger(TIB_EMS_Monitor_TimerTask.class.getName()).log(Level.SEVERE, null, ex1);
            }
            return;
        }

        long pendingMsgCountLimit_Caution = Long.parseLong(props.getProperty("Pending.Messages.Count.Limit.Caution"));
        long pendingMsgCountLimit_Warning = Long.parseLong(props.getProperty("Pending.Messages.Count.Limit.Warning"));
        long pendingMsgCountLimit_Danger = Long.parseLong(props.getProperty("Pending.Messages.Count.Limit.Danger"));

        long pendingMsgSizeLimit_Caution = Long.parseLong(props.getProperty("Pending.Messages.Size.Limit.Caution"));
        long pendingMsgSizeLimit_Warning = Long.parseLong(props.getProperty("Pending.Messages.Size.Limit.Warning"));
        long pendingMsgSizeLimit_Danger = Long.parseLong(props.getProperty("Pending.Messages.Size.Limit.Danger"));

        String color_Caution = props.getProperty("Color.Caution");
        String color_Warning = props.getProperty("Color.Warning");
        String color_Danger = props.getProperty("Color.Danger");
        String color_Other = props.getProperty("Color.Other");

        String rowsData = "";
        int priority = 3;
        for (String enabledEMS : props.getProperty("EMS.Enabled").split("\\|")) {
            if (!enabledEMS.isEmpty()) {
                String Source_EMS_URL = props.getProperty("EMS.URL." + enabledEMS);
                TibjmsAdmin admin;

                try {
                    //System.out.println(String.format("\nConnecting to " + Source_EMS_URL));
                    Logger.getLogger(TIB_EMS_Monitor_TimerTask.class.getName()).log(Level.INFO, "\nConnecting to " + Source_EMS_URL);
                    admin = new TibjmsAdmin(Source_EMS_URL, Source_EMS_User, Source_EMS_PWD);
                    //Logger.getLogger(TIB_EMS_Monitor_TimerTask.class.getName()).log(Level.INFO, "\nConnected to " + Source_EMS_URL);
                } catch (TibjmsAdminException ex) {
                    Logger.getLogger(TIB_EMS_Monitor_TimerTask.class.getName()).log(Level.SEVERE, null, ex);
                    try {
                        Utils.sendMail(SMTPServer, "1", props.getProperty("ALERT.MAIL.FROM.MailID"), props.getProperty("ALERT.MAIL.FROM.Name"),
                                props.getProperty("ALERT.MAIL.TO.MailID"), props.getProperty("ALERT.MAIL.CC.MailID"),
                                props.getProperty("ALERT.MAIL.Subject").replaceFirst("<<DateTime in 'YYYY.MM.DD HH:mm' format>>", Utils.dateFormat.format(new Date())),
                                "Error connecting to EMS Server. Continuing to next server - " + Source_EMS_URL, ex, date);
                    } catch (MessagingException | UnsupportedEncodingException ex1) {
                        Logger.getLogger(TIB_EMS_Monitor_TimerTask.class.getName()).log(Level.SEVERE, null, ex1);
                    }
                    continue;
                }

                QueueInfo[] queues;
                try {
                    queues = admin.getQueues();
                } catch (TibjmsAdminException ex) {
                    Logger.getLogger(TIB_EMS_Monitor_TimerTask.class.getName()).log(Level.SEVERE, null, ex);
                    try {
                        Utils.sendMail(SMTPServer, "1", props.getProperty("ALERT.MAIL.FROM.MailID"), props.getProperty("ALERT.MAIL.FROM.Name"),
                                props.getProperty("ALERT.MAIL.TO.MailID"), props.getProperty("ALERT.MAIL.CC.MailID"),
                                props.getProperty("ALERT.MAIL.Subject").replaceFirst("<<DateTime in 'YYYY.MM.DD HH:mm' format>>", Utils.dateFormat.format(new Date())),
                                "Error getting Queues details from EMS Server - " + Source_EMS_URL + ". Continuing to next server.", ex, date);
                    } catch (MessagingException | UnsupportedEncodingException ex1) {
                        Logger.getLogger(TIB_EMS_Monitor_TimerTask.class.getName()).log(Level.SEVERE, null, ex1);
                    }
                    continue;
                }

                //System.out.println(String.format("\t%10s | %10s | %s", "Pending", "Size MB", "Queue"));
                for (QueueInfo currQ : queues) {
                    try {
                        long pendingCount = currQ.getPendingMessageCount();
                        float pendingSizeGB = Float.parseFloat("" + currQ.getPendingMessageSize()) / 1024 / 1024;
                        if (pendingCount > pendingMsgCountLimit_Caution || pendingSizeGB > pendingMsgSizeLimit_Caution) {
                            //System.out.println(String.format("\t%,10d | %,10.00f | %s", pendingCount, pendingSizeGB, currQ.getName()));
                            String currCountColor = pendingCount > pendingMsgCountLimit_Danger ? color_Danger : (pendingCount > pendingMsgCountLimit_Warning ? color_Warning : (pendingCount > pendingMsgCountLimit_Caution ? color_Caution : color_Other));
                            String currSizeColor = pendingSizeGB > pendingMsgSizeLimit_Danger ? color_Danger : (pendingSizeGB > pendingMsgSizeLimit_Warning ? color_Warning : (pendingSizeGB > pendingMsgSizeLimit_Caution ? color_Caution : color_Other));
                            if (priority > 1 && (currCountColor.equals(color_Danger) || currSizeColor.equals(color_Danger))) {
                                priority = 1;
                            } else if (priority > 2 && (currCountColor.equals(color_Warning) || currSizeColor.equals(color_Warning))) {
                                priority = 2;
                            }
                            rowsData = rowsData
                                    + props.getProperty("ALERT.MAIL.Row")
                                            .replace("<<Pending_MSG_Count_Color>>", currCountColor)
                                            .replace("<<Pending_MSG_Count>>", "" + String.format("%,10d", pendingCount))
                                            .replace("<<Pending_MSG_Size_Color>>", currSizeColor)
                                            .replace("<<Pending_MSG_Size>>", "" + String.format("%,10.2f", pendingSizeGB))
                                            .replace("<<Queue_Name>>", currQ.getName())
                                            .replace("<<EMSInstance>>", enabledEMS)
                                            .replace("<<EMSURL>>", Source_EMS_URL);
                        }
                    } catch (Exception e) {
                        Logger.getLogger(TIB_EMS_Monitor_TimerTask.class.getName()).log(Level.SEVERE, null, e);
                        try {
                            Utils.sendMail(SMTPServer, "1", props.getProperty("ALERT.MAIL.FROM.MailID"), props.getProperty("ALERT.MAIL.FROM.Name"),
                                    props.getProperty("ALERT.MAIL.TO.MailID"), props.getProperty("ALERT.MAIL.CC.MailID"),
                                    props.getProperty("ALERT.MAIL.Subject").replaceFirst("<<DateTime in 'YYYY.MM.DD HH:mm' format>>", Utils.dateFormat.format(new Date())),
                                    "Error getting details from one of the Queue. Continuing to next Queue. Queue Name : " + currQ.getName() + " | Server : " + Source_EMS_URL, e, date);
                        } catch (MessagingException | UnsupportedEncodingException ex1) {
                            Logger.getLogger(TIB_EMS_Monitor_TimerTask.class.getName()).log(Level.SEVERE, null, ex1);
                        }
                    }
                }
                try {
                    admin.close();
                } catch (TibjmsAdminException ex) {
                    Logger.getLogger(TIB_EMS_Monitor_TimerTask.class.getName()).log(Level.SEVERE, null, ex);
                    try {
                            Utils.sendMail(SMTPServer, "1", props.getProperty("ALERT.MAIL.FROM.MailID"), props.getProperty("ALERT.MAIL.FROM.Name"),
                                    props.getProperty("ALERT.MAIL.TO.MailID"), props.getProperty("ALERT.MAIL.CC.MailID"),
                                    props.getProperty("ALERT.MAIL.Subject").replaceFirst("<<DateTime in 'YYYY.MM.DD HH:mm' format>>", Utils.dateFormat.format(new Date())),
                                    "Error closing the EMS Admin Connection - " + Source_EMS_URL, ex, date);
                        } catch (MessagingException | UnsupportedEncodingException ex1) {
                            Logger.getLogger(TIB_EMS_Monitor_TimerTask.class.getName()).log(Level.SEVERE, null, ex1);
                        }
                }
            }
        }

        if(rowsData.length() > 0){
            String html_Message_Body = props.getProperty("ALERT.MAIL.Body")
                    .replace("<<Date Time>>", Utils.dateFormat.format(date))
                    .replace("<<Caution_Color>>", "" + color_Caution)
                    .replace("<<Warning_Color>>", color_Warning)
                    .replace("<<Danger_Color>>", color_Danger)
                    .replace("<<DATA_ROWS>>", rowsData);

            try {
                Utils.sendMail(SMTPServer, "" + priority, props.getProperty("ALERT.MAIL.FROM.MailID"), props.getProperty("ALERT.MAIL.FROM.Name"),
                        props.getProperty("ALERT.MAIL.TO.MailID"), props.getProperty("ALERT.MAIL.CC.MailID"),
                        props.getProperty("ALERT.MAIL.Subject").replaceFirst("<<DateTime in 'YYYY.MM.DD HH:mm' format>>", Utils.dateFormat.format(new Date())),
                        html_Message_Body, date);
            } catch (MessagingException | UnsupportedEncodingException ex1) {
                Logger.getLogger(TIB_EMS_Monitor_TimerTask.class.getName()).log(Level.SEVERE, null, ex1);
            }
            Logger.getLogger(TIB_EMS_Monitor_TimerTask.class.getName()).log(Level.INFO, "email sent!");
        } else {
            Logger.getLogger(TIB_EMS_Monitor_TimerTask.class.getName()).log(Level.INFO, "All Good! No email sent!");
        }
    }
}
