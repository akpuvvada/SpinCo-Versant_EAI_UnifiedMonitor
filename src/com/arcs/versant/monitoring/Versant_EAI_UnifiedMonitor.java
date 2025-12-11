package com.arcs.versant.monitoring;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.Calendar;
import java.util.Properties;
import java.util.Timer;
import java.util.logging.Level;
import java.util.logging.LogManager;
import java.util.logging.Logger;

/**
 *
 * @author Anil Puvvada
 */
public class Versant_EAI_UnifiedMonitor {

    /**
     * @param args the command line arguments
     */
    public static void main(String[] args) {
        // TODO code application logic here

        try {
            LogManager.getLogManager().readConfiguration(new FileInputStream("./resources/logging.properties"));
        } catch (IOException | SecurityException ex) {
            Logger.getLogger(Versant_EAI_UnifiedMonitor.class.getName()).log(Level.SEVERE, null, ex);
            System.out.println(ex.getMessage());
            ex.printStackTrace();
        }

        Properties props1 = new Properties();
        try {
            props1.load(new FileInputStream("./resources/app.properties"));
        } catch (IOException ex) {
            Logger.getLogger(Versant_EAI_UnifiedMonitor.class.getName()).log(Level.SEVERE, null, ex);
            //System.out.println(ex.getMessage());
            //ex.printStackTrace();
            return;
        }

        Calendar firstRun = Calendar.getInstance();
        /**
         * firstRun.add(Calendar.HOUR_OF_DAY, 1) --> will set the start time to
         * next hour, if commented, the service will run every hour at the time
         * the service is started on each hour.
         */
        if (!props1.getProperty("isTestRun").equalsIgnoreCase("true")) {
            firstRun.add(Calendar.HOUR_OF_DAY, 1);
            Logger.getLogger(Versant_EAI_UnifiedMonitor.class.getName()).log(Level.INFO, "Ruuning in 'Normal' mode.");
            System.out.println("Ruuning in 'Normal' mode.");
        } else {
            Logger.getLogger(Versant_EAI_UnifiedMonitor.class.getName()).log(Level.INFO, "Ruuning in 'Test' mode.");
            System.out.println("Ruuning in 'Test' mode.");
        }
        firstRun.set(Calendar.MINUTE, 0);
        firstRun.set(Calendar.SECOND, 0);

        Timer timer = new Timer();
        DTAC_CEH_Monitor_TimerTask DTAC_CEH_Mon_Task = null;
        UnixServerMonitor_TimerTask UnixServerMon_Task = null;
        TIB_EMS_Monitor_TimerTask TibEMS_Mon_Task = null;

        if (props1.getProperty("Start.DTAC_CEH_DB_Monitoring").equalsIgnoreCase("true")) {
            DTAC_CEH_Mon_Task = new DTAC_CEH_Monitor_TimerTask(props1.getProperty("PropFile.DTAC_CEH_DB_Monitoring"));
            try {
                Properties props = new Properties();
                props.load(new FileInputStream(props1.getProperty("PropFile.DTAC_CEH_DB_Monitoring")));
                timer.schedule(DTAC_CEH_Mon_Task, firstRun.getTime(), Long.parseLong(props.getProperty("Sleep.Interval.In.MilliSeconds")));
            } catch (IOException ex) {
                Logger.getLogger(Versant_EAI_UnifiedMonitor.class.getName()).log(Level.SEVERE, null, ex);
                //System.out.println(ex.getMessage());
                //ex.printStackTrace();
                return;
            }
        }

        if (props1.getProperty("Start.UnixServers_Monitoring").equalsIgnoreCase("true")) {
            UnixServerMon_Task = new UnixServerMonitor_TimerTask(props1.getProperty("PropFile.UnixServers_Monitoring"));
            try {
                Properties props = new Properties();
                props.load(new FileInputStream(props1.getProperty("PropFile.UnixServers_Monitoring")));
                timer.schedule(UnixServerMon_Task, firstRun.getTime(), Long.parseLong(props.getProperty("Sleep.Interval.In.MilliSeconds")));
            } catch (IOException ex) {
                Logger.getLogger(Versant_EAI_UnifiedMonitor.class.getName()).log(Level.SEVERE, null, ex);
                //System.out.println(ex.getMessage());
                //ex.printStackTrace();
                return;
            }
        }

        if (props1.getProperty("Start.TIB_EMS_Monitoring").equalsIgnoreCase("true")) {
            TibEMS_Mon_Task = new TIB_EMS_Monitor_TimerTask(props1.getProperty("PropFile.TIB_EMS_Monitoring"));
            try {
                Properties props = new Properties();
                props.load(new FileInputStream(props1.getProperty("PropFile.TIB_EMS_Monitoring")));
                timer.schedule(TibEMS_Mon_Task, firstRun.getTime(), Long.parseLong(props.getProperty("Sleep.Interval.In.MilliSeconds")));
            } catch (IOException ex) {
                Logger.getLogger(Versant_EAI_UnifiedMonitor.class.getName()).log(Level.SEVERE, null, ex);
                //System.out.println(ex.getMessage());
                //ex.printStackTrace();
                return;
            }
        }

        if (props1.getProperty("isTestRun").equalsIgnoreCase("true")) {
            try {
                Thread.sleep(Long.parseLong(props1.getProperty("Sleep.Interval.In.MilliSeconds")));
                //System.out.println("Sleeping");
            } catch (InterruptedException ex) {
                Logger.getLogger(Versant_EAI_UnifiedMonitor.class.getName()).log(Level.SEVERE, null, ex);
                //System.out.println(ex.getMessage());
                //ex.printStackTrace();
            }
        }

        while (true) {
            try {
                Properties props = new Properties();
                props.load(new FileInputStream("./resources/app.properties"));
                if (props.getProperty("shutdown.flag").equalsIgnoreCase("true")) {
                    if (DTAC_CEH_Mon_Task != null) {
                        DTAC_CEH_Mon_Task.cancel();
                    }
                    if (UnixServerMon_Task != null) {
                        UnixServerMon_Task.cancel();
                    }
                    if (TibEMS_Mon_Task != null) {
                        TibEMS_Mon_Task.cancel();
                    }
                    timer.cancel();
                    Logger.getLogger(Versant_EAI_UnifiedMonitor.class.getName()).log(Level.INFO, "Cancelled - will finalize and exit once all running and scheduled jobs are completed.");
                    //System.out.println("Cancelled - will finalize and exit once all running and scheduled jobs are completed.");
                    break;
                } else {
                    try {
                        Thread.sleep(Long.parseLong(props.getProperty("Sleep.Interval.In.MilliSeconds")));
                        //System.out.println("Sleeping");
                    } catch (InterruptedException ex) {
                        Logger.getLogger(Versant_EAI_UnifiedMonitor.class.getName()).log(Level.SEVERE, null, ex);
                        //System.out.println(ex.getMessage());
                        //ex.printStackTrace();
                    }
                }
            } catch (IOException ex) {
                Logger.getLogger(Versant_EAI_UnifiedMonitor.class.getName()).log(Level.SEVERE, null, ex);
                //System.out.println(ex.getMessage());
                //ex.printStackTrace();
                return;
            }
        }
    }
}
