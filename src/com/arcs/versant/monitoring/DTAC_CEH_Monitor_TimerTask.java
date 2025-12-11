package com.arcs.versant.monitoring;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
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
public class DTAC_CEH_Monitor_TimerTask extends TimerTask {

    private final String PropFilePath;

    public DTAC_CEH_Monitor_TimerTask(String PropFilePath) {
        this.PropFilePath = PropFilePath;
    }
    
    @Override
    public void run() {
        Properties resource;
        try {
            resource = new Properties();
            resource.load(new FileInputStream(PropFilePath));
        } catch (IOException ex) {
            Logger.getLogger(DTAC_CEH_Monitor_TimerTask.class.getName()).log(Level.SEVERE, null, ex);
            return;
        }

        final String Danger_Color = resource.getProperty("Color.Danger");
        final String Warning_Color = resource.getProperty("Color.Warning");
        final String Normal_Color = resource.getProperty("Color.Normal");
        
        final int DiskSpace_Limit_Danger = Integer.parseInt(resource.getProperty("DiskSpace.Limit.Danger"));
        final int DiskSpace_Limit_Warning = Integer.parseInt(resource.getProperty("DiskSpace.Limit.Warning"));
        
        final int TableSpace_Limit_Danger = Integer.parseInt(resource.getProperty("TableSpace.Limit.Danger"));
        final int TableSpace_Limit_Warning = Integer.parseInt(resource.getProperty("TableSpace.Limit.Warning"));
        
        for (String Env : resource.getProperty("SupportedEnvs").split("\\|")) {
            //System.out.println("Env : " + Env);
            if(Env.isEmpty())
            {
                continue;
            }
            try {
                Date date = new Date();
                Class.forName(resource.getProperty("DB.Driver.Class"));
                Connection conn = DriverManager.getConnection(resource.getProperty(Env + ".url"), resource.getProperty(Env + ".username"), Utils.decrypt(resource.getProperty(Env + ".password")));
                Statement stmt = conn.createStatement();
                ResultSet DiskSpace_Stats_rs_Data = stmt.executeQuery(resource.getProperty("Query_To_Get_Disk_Stats"));
                DiskSpace_Stats_rs_Data.next();
                float TOTALSPACE = Math.round(Float.parseFloat(DiskSpace_Stats_rs_Data.getString("TOTALSPACE")));
                float FREESPACE = Math.round(Float.parseFloat(DiskSpace_Stats_rs_Data.getString("FREESPACE")));
                float PCT_USED = Math.round(Float.parseFloat(DiskSpace_Stats_rs_Data.getString("PCT_USED")));

                ResultSet TableSpace_Stats_rs_Data = stmt.executeQuery(resource.getProperty("Query_To_Get_TabelSpace_Stats"));
                TableSpace_Stats_rs_Data.next();
                String TABLESPACE_NAME = TableSpace_Stats_rs_Data.getString("TABLESPACE_NAME");
                String TABLESPACE_SIZE = TableSpace_Stats_rs_Data.getString("TABLESPACE_SIZE");
                String USED_SPACE = TableSpace_Stats_rs_Data.getString("USED_SPACE");
                float USED_PERCENT = Math.round(Float.parseFloat(TableSpace_Stats_rs_Data.getString("USED_PERCENT")));

                String PCT_USED_COLOR = PCT_USED >= DiskSpace_Limit_Danger ? Danger_Color : PCT_USED >= DiskSpace_Limit_Warning ? Warning_Color : Normal_Color;
                String USED_PERCENT_COLOR = USED_PERCENT < TableSpace_Limit_Warning ? Normal_Color : USED_PERCENT < TableSpace_Limit_Danger ? Warning_Color : Danger_Color;
                
                if (USED_PERCENT_COLOR.equalsIgnoreCase(Normal_Color) 
                        && PCT_USED_COLOR.equalsIgnoreCase(Normal_Color) 
                        && resource.getProperty("ALERT.MAIL.Level").equalsIgnoreCase("OnlyAlerts"))
                {
                    stmt.close();
                    conn.close();
                    Logger.getLogger(DTAC_CEH_Monitor_TimerTask.class.getName()).log(Level.INFO, "Nothing to report! - " + resource.getProperty(Env + ".url"));
                    continue;
                }

                String PCT_USED_S;
                if(PCT_USED_COLOR.equals(Danger_Color))
                {
                    PCT_USED_S = "<h3><b>" + PCT_USED + "</b></h3>";
                } else if(PCT_USED_COLOR.equals(Warning_Color))
                {
                    PCT_USED_S = "<h4>" + PCT_USED + "</h4>";
                } else {
                    PCT_USED_S = "<h5>" + PCT_USED + "</h5>";
                }

                String USED_PERCENT_S;
                if(USED_PERCENT_COLOR.equals(Danger_Color))
                {
                    USED_PERCENT_S = "<h3><b>" + USED_PERCENT + "</b></h3>";
                } else if(USED_PERCENT_COLOR.equals(Warning_Color))
                {
                    USED_PERCENT_S = "<h4>" + USED_PERCENT + "</h4>";
                } else {
                    USED_PERCENT_S = "<h5>" + USED_PERCENT + "</h5>";
                }

                String html_Message_Body = resource.getProperty("ALERT.MAIL.Body")
                        .replace("<<Date Time>>", Utils.dateFormat.format(date))
                        .replace("<<TABLESPACE_NAME>>", TABLESPACE_NAME)
                        .replace("<<TABLESPACE_SIZE>>", TABLESPACE_SIZE)
                        .replace("<<USED_SPACE>>", USED_SPACE)
                        .replace("<<USED_PERCENT>>", USED_PERCENT_S)
                        .replace("<<TOTALSPACE>>", "" + TOTALSPACE)
                        .replace("<<FREESPACE>>", "" + FREESPACE)
                        .replace("<<PCT_USED>>", PCT_USED_S)
                        .replace("<<PCT_USED_COLOR>>", PCT_USED_COLOR)
                        .replace("<<USED_PERCENT_COLOR>>", USED_PERCENT_COLOR);

                try {
                    Utils.sendMail(resource.getProperty("ALERT.SMTP.Server"),
                            (USED_PERCENT_COLOR.equalsIgnoreCase(Danger_Color) || PCT_USED_COLOR.equalsIgnoreCase(Danger_Color)) ? "1" : (USED_PERCENT_COLOR.equalsIgnoreCase(Normal_Color) && PCT_USED_COLOR.equalsIgnoreCase(Normal_Color)) ? "3" : "2",
                            resource.getProperty("ALERT.MAIL.FROM.MailID"),
                            Env + " DB Monitor",
                            resource.getProperty("ALERT.MAIL.TO.MailID"),
                            resource.getProperty("ALERT.MAIL.CC.MailID"),
                            resource.getProperty("ALERT.MAIL.Subject").replaceFirst("<<DateTime in 'YYYY.MM.DD HH:mm' format>>", Utils.dateFormat.format(date)).replaceFirst("<<ENV>>", Env),
                            html_Message_Body,
                            date);
                } catch (MessagingException | UnsupportedEncodingException ex) {
                    Logger.getLogger(DTAC_CEH_Monitor_TimerTask.class.getName()).log(Level.SEVERE, null, ex);
                }

                stmt.close();
                conn.close();
                Logger.getLogger(DTAC_CEH_Monitor_TimerTask.class.getName()).log(Level.INFO, "Report Sent - " + resource.getProperty(Env + ".url"));
            } catch (ClassNotFoundException | SQLException ex) {
                Logger.getLogger(DTAC_CEH_Monitor_TimerTask.class.getName()).log(Level.SEVERE, null, ex);
                Date date = new Date();
                try {
                    Utils.sendMail(resource.getProperty("ALERT.SMTP.Server"),
                            "1",
                            resource.getProperty("ALERT.MAIL.FROM.MailID"),
                            "DB Monitor",
                            resource.getProperty("ALERT.MAIL.TO.MailID"),
                            resource.getProperty("ALERT.MAIL.CC.MailID"),
                            resource.getProperty("ALERT.MAIL.Subject.ERROR").replaceFirst("<<DateTime in 'YYYY.MM.DD HH:mm' format>>", Utils.dateFormat.format(date)).replaceFirst("<<ENV>>", Env),
                            "Error while reading Properties file -> " + PropFilePath,
                            ex,
                            date);
                } catch (MessagingException | UnsupportedEncodingException ex1) {
                    Logger.getLogger(UnixServerMonitor_TimerTask.class.getName()).log(Level.SEVERE, null, ex1);
                }
            }
        }
    }
}
