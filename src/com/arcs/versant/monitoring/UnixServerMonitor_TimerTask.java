package com.arcs.versant.monitoring;

import com.jcraft.jsch.Channel;
import com.jcraft.jsch.ChannelExec;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.JSchException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UnsupportedEncodingException;
import java.util.ArrayList;
import java.util.Date;
import java.util.Properties;
import java.util.Scanner;
import java.util.TimerTask;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.mail.MessagingException;

/**
 *
 * @author Anil Puvvada
 */
public class UnixServerMonitor_TimerTask extends TimerTask {
    
    private final String PropFilePath;
    
    public UnixServerMonitor_TimerTask(String PropFilePath) {
        this.PropFilePath = PropFilePath;
    }
    
    @Override
    public void run() {
        Date date = new Date();
        Properties AppProps;
        try {
            AppProps = new Properties();
            AppProps.load(new FileInputStream(PropFilePath));
        } catch (IOException ex) {
            Logger.getLogger(UnixServerMonitor_TimerTask.class.getName()).log(Level.SEVERE, null, ex);
            return;
        }
        
        int columnCount = Integer.parseInt(AppProps.getProperty("File.Column.Count"));
        
        {
            Properties JSchProps = new Properties();
            JSchProps.put("StrictHostKeyChecking", "no");
            JSchProps.put("PreferredAuthentications", "password");
            
            String username = AppProps.getProperty("User");
            
            String html_message_DiskSpace = AppProps.getProperty("ALERT.MAIL.Body.DiskSpace");
            String html_message_Memory = AppProps.getProperty("ALERT.MAIL.Body.Memory");
            String html_message_CPU = AppProps.getProperty("ALERT.MAIL.Body.CPU");
            
            String MountsList = AppProps.getProperty("Monitored.Mounts");
            
            int CPU_Mail_Priority = 0;
            int Memory_Mail_Priority = 0;
            int Disk_Mail_Priority = 0;
            
            try {
                ArrayList<ServerData> data = new ArrayList<>();
                
                Scanner serversFile = new Scanner(new File(AppProps.getProperty("File.Servers")));
                
                while (serversFile.hasNext()) {
                    String[] tokens = serversFile.next().split(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)", -1);
                    if (tokens == null) {
                        Logger.getLogger(UnixServerMonitor_TimerTask.class.getName()).log(Level.INFO, "Empty Row");
                        continue;
                    }
                    if (tokens.length != columnCount) {
                        Logger.getLogger(UnixServerMonitor_TimerTask.class.getName()).log(Level.INFO, "Incomplete Columns in the row - Expected " + columnCount + " columns, got " + tokens.length + " columns.");
                        try {
                            Utils.sendMail(AppProps.getProperty("ALERT.SMTP.Server"),
                                    "1",
                                    AppProps.getProperty("ALERT.MAIL.FROM.MailID"),
                                    "Unix Server Monitor",
                                    AppProps.getProperty("ALERT.MAIL.TO.MailID"),
                                    AppProps.getProperty("ALERT.MAIL.CC.MailID"),
                                    AppProps.getProperty("ALERT.MAIL.Subject.ERROR").replaceFirst("<<DateTime in 'YYYY.MM.DD HH:mm' format>>",
                                    Utils.dateFormat.format(date)),
                                    "Error while reading Properties file -> " + PropFilePath,
                                    new Exception("INFO : Incomplete Columns in the row - Expected " + columnCount + " columns, got " + tokens.length + " columns " + "in file " + AppProps.getProperty("File.Servers") + ". Skipped the line."),
                                    date);
                        } catch (MessagingException | UnsupportedEncodingException ex1) {
                            Logger.getLogger(UnixServerMonitor_TimerTask.class.getName()).log(Level.SEVERE, null, ex1);
                        }
                        continue;
                    }
                    if (tokens[0].trim().startsWith("#")) {
                        Logger.getLogger(UnixServerMonitor_TimerTask.class.getName()).log(Level.INFO, "Skipped Commented Line");
                        continue;
                    }
                    
                    ServerData currServer = new ServerData(tokens[1], tokens[0], tokens[2], tokens[3]);
                    
                    try {
                        com.jcraft.jsch.Session session = (new JSch()).getSession(username, tokens[1], 22);
                        session.setPassword(Utils.decrypt(AppProps.getProperty(tokens[0])));
                        session.setConfig(JSchProps);
                        session.connect();
                        Logger.getLogger(UnixServerMonitor_TimerTask.class.getName()).log(Level.INFO, "Connected : " + tokens[1]);
                        
                        Channel channel = session.openChannel("exec");
                        ((ChannelExec) channel).setCommand("df; echo " + Utils.uuid_delimitter + "; free; echo " + Utils.uuid_delimitter + "; mpstat");
                        channel.setInputStream(null);
                        ((ChannelExec) channel).setErrStream(System.err);
                        
                        String commandOutput = "";
                        InputStream in = channel.getInputStream();
                        channel.connect();
                        byte[] tmp = new byte[1024];
                        while (true) {
                            while (in.available() > 0) {
                                int i = in.read(tmp, 0, 1024);
                                if (i < 0) {
                                    break;
                                }
                                commandOutput = commandOutput + new String(tmp, 0, i);
                            }
                            if (channel.isClosed()) {
                                Logger.getLogger(UnixServerMonitor_TimerTask.class.getName()).log(Level.INFO, "exit-status: " + channel.getExitStatus());
                                break;
                            }
                            try {
                                Thread.sleep(1000);
                            } catch (Exception ee) {
                                Logger.getLogger(UnixServerMonitor_TimerTask.class.getName()).log(Level.SEVERE, null, ee);
                            }
                        }
                        
                        channel.disconnect();
                        session.disconnect();
                        
                        String[] outputs = commandOutput.split(Utils.uuid_delimitter);
                        {
                            DiskSpaceData currDSData = new DiskSpaceData();
                            
                            String[] lines = outputs[0].split("\n");
                            for (String line : lines) {
                                if (line.contains("1K-blocks") && line.contains("Mounted on")) {
                                    continue;
                                }
                                String[] columns = line.split("\\s+");
                                if(MountsList.contains("|" + columns[df_Columns.Mountedon.getValue()] + "|"))
                                {
                                    currDSData.addMountData(new MountData(columns[df_Columns.Filesystem.getValue()],
                                            Long.parseLong(columns[df_Columns.K_blocks.getValue()]),
                                            Long.parseLong(columns[df_Columns.Used.getValue()]),
                                            Long.parseLong(columns[df_Columns.Available.getValue()]),
                                            Float.parseFloat(columns[df_Columns.Use_Percent.getValue()].replace("%", "")),
                                            columns[df_Columns.Mountedon.getValue()]));
                                }
                            }
                            currServer.setDiskData(currDSData);
                        }
                        {
                            MemoryData currMData = new MemoryData(0, 0, 0, 0, 0, 0);
                            String[] lines = outputs[1].split("\n");
                            for (String line : lines) {
                                if (line.startsWith("Mem:")) {
                                    String[] columns = line.split("\\s+");
                                    currMData.setMem_Total(Long.parseLong(columns[1]));
                                    currMData.setMem_Used(Long.parseLong(columns[2]));
                                    currMData.setMem_Free(Long.parseLong(columns[3]));
                                    currMData.setMem_PercentUsed(((float) currMData.getMem_Used() / (float) currMData.getMem_Total()) * 100);
                                }
                                if (line.startsWith("Swap:")) {
                                    String[] columns = line.split("\\s+");
                                    currMData.setSwap_Total(Long.parseLong(columns[1]));
                                    currMData.setSwap_Used(Long.parseLong(columns[2]));
                                    currMData.setSwap_Free(Long.parseLong(columns[3]));
                                    currMData.setSwap_PercentUsed(((float) currMData.getSwap_Used() / (float) currMData.getSwap_Total()) * 100);
                                }
                            }
                            currServer.setMemory(currMData);
                        }
                        {
                            CPUData currCPUData = new CPUData(0, 0);
                            String[] lines = outputs[2].split("\n");
                            currCPUData.setTotal_CPUs(Integer.parseInt(lines[1].split("\\(")[2].split(" ")[0]));
                            currCPUData.setIdle(Float.parseFloat(lines[4].split("\\s+")[12]));
                            currServer.setCPU(currCPUData);
                        }
                        data.add(currServer);
                        Logger.getLogger(UnixServerMonitor_TimerTask.class.getName()).log(Level.INFO, "DONE");
                    } catch (JSchException | IOException ex) {
                        Logger.getLogger(UnixServerMonitor_TimerTask.class.getName()).log(Level.SEVERE, null, ex);
                        try {
                            Utils.sendMail(AppProps.getProperty("ALERT.SMTP.Server"),
                                    "1",
                                    AppProps.getProperty("ALERT.MAIL.FROM.MailID"),
                                    "Unix Server Monitor",
                                    AppProps.getProperty("ALERT.MAIL.TO.MailID"),
                                    AppProps.getProperty("ALERT.MAIL.CC.MailID"),
                                    AppProps.getProperty("ALERT.MAIL.Subject.ERROR").replaceFirst("<<DateTime in 'YYYY.MM.DD HH:mm' format>>",
                                    Utils.dateFormat.format(date)),
                                    "Error while getting Unix Server usage details from -> " + currServer.getServer() + " in " + currServer.getEnv(),
                                    ex,
                                    date);
                        } catch (MessagingException | UnsupportedEncodingException ex1) {
                            Logger.getLogger(UnixServerMonitor_TimerTask.class.getName()).log(Level.SEVERE, null, ex1);
                        }
                    }
                }
                serversFile.close();
                {
                    ArrayList<String> CPU_Danger_Rows = new ArrayList<>();
                    ArrayList<String> CPU_Warning_Rows = new ArrayList<>();
                    ArrayList<String> CPU_Caution_Rows = new ArrayList<>();
                    ArrayList<String> CPU_Notice_Rows = new ArrayList<>();
                    
                    ArrayList<String> Memory_Danger_Rows = new ArrayList<>();
                    ArrayList<String> Memory_Warning_Rows = new ArrayList<>();
                    ArrayList<String> Memory_Caution_Rows = new ArrayList<>();
                    ArrayList<String> Memory_Notice_Rows = new ArrayList<>();
                    
                    ArrayList<String> Disk_Danger_Rows = new ArrayList<>();
                    ArrayList<String> Disk_Warning_Rows = new ArrayList<>();
                    ArrayList<String> Disk_Caution_Rows = new ArrayList<>();
                    ArrayList<String> Disk_Notice_Rows = new ArrayList<>();
                    
                    float Notice_Limit_DiskSpace = Float.parseFloat(AppProps.getProperty("DiskSpace.Limit.Notice"));
                    float Cuation_Limit_DiskSpace = Float.parseFloat(AppProps.getProperty("DiskSpace.Limit.Caution"));
                    float Warning_Limit_DiskSpace = Float.parseFloat(AppProps.getProperty("DiskSpace.Limit.Warning"));
                    float Danger_Limit_DiskSpace = Float.parseFloat(AppProps.getProperty("DiskSpace.Limit.Danger"));
                    
                    float Notice_Limit_Memory = Float.parseFloat(AppProps.getProperty("Memory.Limit.Notice"));
                    float Cuation_Limit_Memory = Float.parseFloat(AppProps.getProperty("Memory.Limit.Caution"));
                    float Warning_Limit_Memory = Float.parseFloat(AppProps.getProperty("Memory.Limit.Warning"));
                    float Danger_Limit_Memory = Float.parseFloat(AppProps.getProperty("Memory.Limit.Danger"));
                    
                    float Notice_Limit_CPU = Float.parseFloat(AppProps.getProperty("CPU.Limit.Notice"));
                    float Cuation_Limit_CPU = Float.parseFloat(AppProps.getProperty("CPU.Limit.Caution"));
                    float Warning_Limit_CPU = Float.parseFloat(AppProps.getProperty("CPU.Limit.Warning"));
                    float Danger_Limit_CPU = Float.parseFloat(AppProps.getProperty("CPU.Limit.Danger"));
                    
                    String Other_Color = AppProps.getProperty("Color.Other");
                    String Notice_Color = AppProps.getProperty("Color.Notice");
                    String Cuation_Color = AppProps.getProperty("Color.Caution");
                    String Warning_Color = AppProps.getProperty("Color.Warning");
                    String Danger_Color = AppProps.getProperty("Color.Danger");
                    
                    for (ServerData currServer : data) {
                        String ServerName = currServer.getServer();
                        {
                            float CPUIdle = currServer.getCPU().getIdle();
                            if (CPUIdle <= Notice_Limit_CPU) {
                                if (CPUIdle <= Danger_Limit_CPU) {
                                    CPU_Danger_Rows.add(AppProps.getProperty("ALERT.MAIL.Row.CPU")
                                            .replace("<<Server>>", ServerName)
                                            .replace("<<color>>", Danger_Color)
                                            .replace("<<CPU>>", "" + CPUIdle)
                                            .replace("<<CPUs>>", "" + currServer.getCPU().getTotal_CPUs())
                                    );
                                    CPU_Mail_Priority = 1;
                                } else if (CPUIdle <= Warning_Limit_CPU) {
                                    CPU_Warning_Rows.add(AppProps.getProperty("ALERT.MAIL.Row.CPU")
                                            .replace("<<Server>>", ServerName)
                                            .replace("<<color>>", Warning_Color)
                                            .replace("<<CPU>>", "" + CPUIdle)
                                            .replace("<<CPUs>>", "" + currServer.getCPU().getTotal_CPUs())
                                    );
                                    if (CPU_Mail_Priority < 2) {
                                        CPU_Mail_Priority = 2;
                                    }
                                } else if (CPUIdle <= Cuation_Limit_CPU) {
                                    CPU_Caution_Rows.add(AppProps.getProperty("ALERT.MAIL.Row.CPU")
                                            .replace("<<Server>>", ServerName)
                                            .replace("<<color>>", Cuation_Color)
                                            .replace("<<CPU>>", "" + CPUIdle)
                                            .replace("<<CPUs>>", "" + currServer.getCPU().getTotal_CPUs())
                                    );
                                    if (CPU_Mail_Priority < 2) {
                                        CPU_Mail_Priority = 2;
                                    }
                                } else if (CPUIdle <= Notice_Limit_CPU) {
                                    CPU_Notice_Rows.add(AppProps.getProperty("ALERT.MAIL.Row.CPU")
                                            .replace("<<Server>>", ServerName)
                                            .replace("<<color>>", Notice_Color)
                                            .replace("<<CPU>>", "" + CPUIdle)
                                            .replace("<<CPUs>>", "" + currServer.getCPU().getTotal_CPUs())
                                    );
                                    if (CPU_Mail_Priority < 1) {
                                        CPU_Mail_Priority = 3;
                                    }
                                }
                            }
                        }
                        {
                            float MemoryUsedPercent = currServer.getMemory().getMem_PercentUsed();
                            if (MemoryUsedPercent >= Notice_Limit_Memory) {
                                if (MemoryUsedPercent >= Danger_Limit_Memory) {
                                    Memory_Danger_Rows.add(AppProps.getProperty("ALERT.MAIL.Row.Memory")
                                            .replace("<<Server>>", ServerName)
                                            .replace("<<color>>", Danger_Color)
                                            .replace("<<Used Memory %>>", "" + MemoryUsedPercent)
                                            .replace("<<Total>>", String.format("%,d", currServer.getMemory().getMem_Total()))
                                            .replace("<<Available>>", String.format("%,d", currServer.getMemory().getMem_Free()))
                                    );
                                    Memory_Mail_Priority = 1;
                                } else if (MemoryUsedPercent >= Warning_Limit_Memory) {
                                    Memory_Warning_Rows.add(AppProps.getProperty("ALERT.MAIL.Row.Memory")
                                            .replace("<<Server>>", ServerName)
                                            .replace("<<color>>", Warning_Color)
                                            .replace("<<Used Memory %>>", "" + MemoryUsedPercent)
                                            .replace("<<Total>>", String.format("%,d", currServer.getMemory().getMem_Total()))
                                            .replace("<<Available>>", String.format("%,d", currServer.getMemory().getMem_Free()))
                                    );
                                    if (Memory_Mail_Priority < 2) {
                                        Memory_Mail_Priority = 2;
                                    }
                                } else if (MemoryUsedPercent >= Cuation_Limit_Memory) {
                                    Memory_Caution_Rows.add(AppProps.getProperty("ALERT.MAIL.Row.Memory")
                                            .replace("<<Server>>", ServerName)
                                            .replace("<<color>>", Cuation_Color)
                                            .replace("<<Used Memory %>>", "" + MemoryUsedPercent)
                                            .replace("<<Total>>", String.format("%,d", currServer.getMemory().getMem_Total()))
                                            .replace("<<Available>>", String.format("%,d", currServer.getMemory().getMem_Free()))
                                    );
                                    if (Memory_Mail_Priority < 2) {
                                        Memory_Mail_Priority = 2;
                                    }
                                } else if (MemoryUsedPercent >= Notice_Limit_Memory) {
                                    Memory_Notice_Rows.add(AppProps.getProperty("ALERT.MAIL.Row.Memory")
                                            .replace("<<Server>>", ServerName)
                                            .replace("<<color>>", Notice_Color)
                                            .replace("<<Used Memory %>>", "" + MemoryUsedPercent)
                                            .replace("<<Total>>", String.format("%,d", currServer.getMemory().getMem_Total()))
                                            .replace("<<Available>>", String.format("%,d", currServer.getMemory().getMem_Free()))
                                    );
                                    if (Memory_Mail_Priority < 1) {
                                        Memory_Mail_Priority = 3;
                                    }
                                }
                            }
                        }
                        {
                            DiskSpaceData currServer_DiskData = currServer.getDiskData();
                            if(currServer_DiskData.isAboveLimit(Notice_Limit_DiskSpace))
                            {
                                String currServer_DiskSPace_Row = AppProps.getProperty("ALERT.MAIL.Row.DiskSpace").replace("<<Server>>", ServerName);
                                int severity = 0;
                                for (MountData cM : currServer_DiskData.getData()) {
                                    float currDiskUsePercent = cM.getUse_Percent();
                                    String currMount = cM.getMounted_On();
                                    if (currDiskUsePercent > Notice_Limit_DiskSpace) {
                                        if (currMount.startsWith("/ParisReports")) {
                                            currServer_DiskSPace_Row = currServer_DiskSPace_Row.replace("<</ParisReports>>", "" + currDiskUsePercent);
                                            if (currDiskUsePercent >= Danger_Limit_DiskSpace) {
                                                currServer_DiskSPace_Row = currServer_DiskSPace_Row.replace("<<color_/ParisReports>>", "" + Danger_Color);
                                                severity = 4;
                                            } else if (currDiskUsePercent >= Warning_Limit_DiskSpace) {
                                                currServer_DiskSPace_Row = currServer_DiskSPace_Row.replace("<<color_/ParisReports>>", "" + Warning_Color);
                                                if (severity < 3) {
                                                    severity = 3;
                                                }
                                            } else if (currDiskUsePercent >= Cuation_Limit_DiskSpace) {
                                                currServer_DiskSPace_Row = currServer_DiskSPace_Row.replace("<<color_/ParisReports>>", "" + Cuation_Color);
                                                if (severity < 2) {
                                                    severity = 2;
                                                }
                                            } else if (currDiskUsePercent >= Notice_Limit_DiskSpace) {
                                                currServer_DiskSPace_Row = currServer_DiskSPace_Row.replace("<<color_/ParisReports>>", "" + Notice_Color);
                                                if (severity < 1) {
                                                    severity = 1;
                                                }
                                            } else {
                                                currServer_DiskSPace_Row = currServer_DiskSPace_Row.replace("<<color_/ParisReports>>", "" + Other_Color);
                                            }
                                        } else {
                                            currServer_DiskSPace_Row = currServer_DiskSPace_Row.replace("<<" + currMount + ">>", "" + currDiskUsePercent);
                                            if (currDiskUsePercent >= Danger_Limit_DiskSpace) {
                                                currServer_DiskSPace_Row = currServer_DiskSPace_Row.replace("<<color_" + currMount + ">>", "" + Danger_Color);
                                                severity = 4;
                                            } else if (currDiskUsePercent >= Warning_Limit_DiskSpace) {
                                                currServer_DiskSPace_Row = currServer_DiskSPace_Row.replace("<<color_" + currMount + ">>", "" + Warning_Color);
                                                if (severity < 3) {
                                                    severity = 3;
                                                }
                                            } else if (currDiskUsePercent >= Cuation_Limit_DiskSpace) {
                                                currServer_DiskSPace_Row = currServer_DiskSPace_Row.replace("<<color_" + currMount + ">>", "" + Cuation_Color);
                                                if (severity < 2) {
                                                    severity = 2;
                                                }
                                            } else if (currDiskUsePercent >= Notice_Limit_DiskSpace) {
                                                currServer_DiskSPace_Row = currServer_DiskSPace_Row.replace("<<color_" + currMount + ">>", "" + Notice_Color);
                                                if (severity < 1) {
                                                    severity = 1;
                                                }
                                            } else {
                                                currServer_DiskSPace_Row = currServer_DiskSPace_Row.replace("<<color_" + currMount + ">>", "" + Other_Color);
                                            }
                                        }
                                    }
                                }
                                switch (severity) {
                                    case 4:
                                        Disk_Danger_Rows.add(currServer_DiskSPace_Row);
                                        Disk_Mail_Priority = 1;
                                        break;
                                    case 3:
                                        Disk_Warning_Rows.add(currServer_DiskSPace_Row);
                                        if (Disk_Mail_Priority < 2) {
                                            Disk_Mail_Priority = 2;
                                        }
                                        break;
                                    case 2:
                                        Disk_Caution_Rows.add(currServer_DiskSPace_Row);
                                        if (Disk_Mail_Priority < 2) {
                                            Disk_Mail_Priority = 2;
                                        }
                                        break;
                                    case 1:
                                        Disk_Notice_Rows.add(currServer_DiskSPace_Row);
                                        if (Disk_Mail_Priority < 1) {
                                            Disk_Mail_Priority = 3;
                                        }
                                        break;
                                    default:
                                        break;
                                }
                            }
                        }
                    }
                    {
                        {
                            String Rows = "";
                            for (String cRow : CPU_Danger_Rows) {
                                Rows = Rows + cRow;
                            }
                            for (String cRow : CPU_Warning_Rows) {
                                Rows = Rows + cRow;
                            }
                            for (String cRow : CPU_Caution_Rows) {
                                Rows = Rows + cRow;
                            }
                            for (String cRow : CPU_Notice_Rows) {
                                Rows = Rows + cRow;
                            }
                            html_message_CPU = html_message_CPU
                                    .replace("<<Date Time>>", Utils.dateFormat.format(date))
                                    .replace("<<Data Rows>>", Rows);
                        }
                        {
                            String Rows = "";
                            for (String cRow : Memory_Danger_Rows) {
                                Rows = Rows + cRow;
                            }
                            for (String cRow : Memory_Warning_Rows) {
                                Rows = Rows + cRow;
                            }
                            for (String cRow : Memory_Caution_Rows) {
                                Rows = Rows + cRow;
                            }
                            for (String cRow : Memory_Notice_Rows) {
                                Rows = Rows + cRow;
                            }
                            html_message_Memory = html_message_Memory
                                    .replace("<<Date Time>>", Utils.dateFormat.format(date))
                                    .replace("<<Data Rows>>", Rows);
                        }
                        {
                            String Rows = "";
                            for (String cRow : Disk_Danger_Rows) {
                                Rows = Rows + cRow.replaceAll("<<[^<>]*>>", "");
                            }
                            for (String cRow : Disk_Warning_Rows) {
                                Rows = Rows + cRow.replaceAll("<<[^<>]*>>", "");
                            }
                            for (String cRow : Disk_Caution_Rows) {
                                Rows = Rows + cRow.replaceAll("<<[^<>]*>>", "");
                            }
                            for (String cRow : Disk_Notice_Rows) {
                                Rows = Rows + cRow.replaceAll("<<[^<>]*>>", "");
                            }
                            html_message_DiskSpace = html_message_DiskSpace
                                    .replace("<<Date Time>>", Utils.dateFormat.format(date))
                                    .replace("<<Data Rows>>", Rows);
                        }
                    }
                }
            } catch (FileNotFoundException ex) {
                Logger.getLogger(UnixServerMonitor_TimerTask.class.getName()).log(Level.SEVERE, null, ex);
                try {
                    Utils.sendMail(AppProps.getProperty("ALERT.SMTP.Server"),
                            "1",
                            AppProps.getProperty("ALERT.MAIL.FROM.MailID"),
                            "Unix Server Monitor",
                            AppProps.getProperty("ALERT.MAIL.TO.MailID"),
                            AppProps.getProperty("ALERT.MAIL.CC.MailID"),
                            AppProps.getProperty("ALERT.MAIL.Subject.ERROR").replaceFirst("<<DateTime in 'YYYY.MM.DD HH:mm' format>>",
                                    Utils.dateFormat.format(date)),
                            "Error while parsing Unix Server usage details retrived.",
                            ex,
                            date);
                } catch (MessagingException | UnsupportedEncodingException ex1) {
                    Logger.getLogger(UnixServerMonitor_TimerTask.class.getName()).log(Level.SEVERE, null, ex1);
                }
                return;
            }
            
            {
                Logger.getLogger(UnixServerMonitor_TimerTask.class.getName()).log(Level.INFO, html_message_CPU);
                Logger.getLogger(UnixServerMonitor_TimerTask.class.getName()).log(Level.INFO, html_message_Memory);
                Logger.getLogger(UnixServerMonitor_TimerTask.class.getName()).log(Level.INFO, html_message_DiskSpace);
            }
            
            try {
                if (CPU_Mail_Priority != 0) {
                    Utils.sendMail(AppProps.getProperty("ALERT.SMTP.Server"),
                            "" + CPU_Mail_Priority,
                            AppProps.getProperty("ALERT.MAIL.FROM.MailID"),
                            "Unix Server Monitor - CPU",
                            AppProps.getProperty("ALERT.MAIL.TO.MailID"),
                            AppProps.getProperty("ALERT.MAIL.CC.MailID"),
                            AppProps.getProperty("ALERT.MAIL.Subject.CPU").replaceFirst("<<DateTime in 'YYYY.MM.DD HH:mm' format>>", Utils.dateFormat.format(date)),
                            html_message_CPU,
                            date);
                }
                
                if (Memory_Mail_Priority != 0) {
                    Utils.sendMail(AppProps.getProperty("ALERT.SMTP.Server"),
                            "" + Memory_Mail_Priority,
                            AppProps.getProperty("ALERT.MAIL.FROM.MailID"),
                            "Unix Server Monitor - Memory",
                            AppProps.getProperty("ALERT.MAIL.TO.MailID"),
                            AppProps.getProperty("ALERT.MAIL.CC.MailID"),
                            AppProps.getProperty("ALERT.MAIL.Subject.Memory").replaceFirst("<<DateTime in 'YYYY.MM.DD HH:mm' format>>", Utils.dateFormat.format(date)),
                            html_message_Memory,
                            date);
                }
                
                if (Disk_Mail_Priority != 0) {
                    Utils.sendMail(AppProps.getProperty("ALERT.SMTP.Server"),
                            "" + Disk_Mail_Priority,
                            AppProps.getProperty("ALERT.MAIL.FROM.MailID"),
                            "Unix Server Monitor - DiskSpace",
                            AppProps.getProperty("ALERT.MAIL.TO.MailID"),
                            AppProps.getProperty("ALERT.MAIL.CC.MailID"),
                            AppProps.getProperty("ALERT.MAIL.Subject.DiskSpace").replaceFirst("<<DateTime in 'YYYY.MM.DD HH:mm' format>>", Utils.dateFormat.format(date)),
                            html_message_DiskSpace,
                            date);
                }
            } catch (UnsupportedEncodingException | MessagingException ex) {
                Logger.getLogger(UnixServerMonitor_TimerTask.class.getName()).log(Level.SEVERE, null, ex);
                try {
                    Utils.sendMail(AppProps.getProperty("ALERT.SMTP.Server"),
                            "1",
                            AppProps.getProperty("ALERT.MAIL.FROM.MailID"),
                            "Unix Server Monitor",
                            AppProps.getProperty("ALERT.MAIL.TO.MailID"),
                            AppProps.getProperty("ALERT.MAIL.CC.MailID"),
                            AppProps.getProperty("ALERT.MAIL.Subject.ERROR").replaceFirst("<<DateTime in 'YYYY.MM.DD HH:mm' format>>",
                                    Utils.dateFormat.format(date)),
                            "Error while emailing Unix Server usage details.",
                            ex,
                            date);
                } catch (MessagingException | UnsupportedEncodingException ex1) {
                    Logger.getLogger(UnixServerMonitor_TimerTask.class.getName()).log(Level.SEVERE, null, ex1);
                }
            }
        }
    }
    
    public class CPUData {

        private int Total_CPUs;
        private float idle;
        
        public CPUData(int Total_CPUs, float idle) {
            this.Total_CPUs = Total_CPUs;
            this.idle = idle;
        }
        
        public int getTotal_CPUs() {
            return Total_CPUs;
        }
        
        public void setTotal_CPUs(int Total_CPUs) {
            this.Total_CPUs = Total_CPUs;
        }
        
        public float getIdle() {
            return idle;
        }
        
        public void setIdle(float idle) {
            this.idle = idle;
        }
    }
    
    public class DiskSpaceData {

        private ArrayList<MountData> data = new ArrayList<>();
        
        /**
         * Check if any of the Disk usage is above the specified limit.If exists, return true, else false.
         * @param limit
         * @return 
         **/
        public boolean isAboveLimit(float limit)
        {
            if (data.stream().anyMatch(cMD -> (cMD.getUse_Percent() > limit))) {
                //Logger.getLogger(UnixServerMonitor_TimerTask.class.getName()).log(Level.INFO, "true");
                return true;
            }
            /*for(MountData cMD : data)
            {
                System.out.println(cMD.getUse_Percent() + " | " + limit + " | " + cMD.getMounted_On());
                if(cMD.getUse_Percent() > limit)
                {
                    Logger.getLogger(UnixServerMonitor_TimerTask.class.getName()).log(Level.INFO, "true");
                    return true;
                }
            }*/
            //Logger.getLogger(UnixServerMonitor_TimerTask.class.getName()).log(Level.INFO, "false");
            return false;
        }
        
        public DiskSpaceData() {
        }
        
        public ArrayList<MountData> getData() {
            return data;
        }
        
        public void setData(ArrayList<MountData> data) {
            this.data = data;
        }
        
        public void addMountData(MountData m_Data) {
            data.add(m_Data);
        }
        
        public String getHTML_AsTable(float caution, float warning, float danger, boolean exceptionsOnly) {
            String htmlTable = "<table>" + data.get(0).getHTMLTableHeaderRow();
            for (MountData curr_Data : data) {
                htmlTable = htmlTable + curr_Data.getHTML_AsRow(caution, warning, danger, exceptionsOnly);
            }
            return htmlTable + "</table>";
        }
    }
    
    public class MemoryData {

        private long Mem_Total;
        private long Mem_Used;
        private long Mem_Free;
        private float Mem_PercentUsed;
        private long Swap_Total;
        private long Swap_Used;
        private long Swap_Free;
        private float Swap_PercentUsed;
        
        public MemoryData(long Mem_Total, long Mem_Used, long Mem_Free, long Swap_Total, long Swap_Used, long Swap_Free) {
            this.Mem_Total = Mem_Total;
            this.Mem_Used = Mem_Used;
            this.Mem_Free = Mem_Free;
            this.Mem_PercentUsed = ((float) Mem_Used / (float) Mem_Total) * 100;
            
            this.Swap_Total = Swap_Total;
            this.Swap_Used = Swap_Used;
            this.Swap_Free = Swap_Free;
            this.Swap_PercentUsed = ((float) Swap_Used / (float) Swap_Total) * 100;
        }
        
        public long getMem_Total() {
            return Mem_Total;
        }
        
        public void setMem_Total(long Mem_Total) {
            this.Mem_Total = Mem_Total;
        }
        
        public long getMem_Used() {
            return Mem_Used;
        }
        
        public void setMem_Used(long Mem_Used) {
            this.Mem_Used = Mem_Used;
        }
        
        public long getMem_Free() {
            return Mem_Free;
        }
        
        public void setMem_Free(long Mem_Free) {
            this.Mem_Free = Mem_Free;
        }
        
        public float getMem_PercentUsed() {
            return Mem_PercentUsed;
        }
        
        public void setMem_PercentUsed(float Mem_PercentUsed) {
            this.Mem_PercentUsed = Mem_PercentUsed;
        }
        
        public long getSwap_Total() {
            return Swap_Total;
        }
        
        public void setSwap_Total(long Swap_Total) {
            this.Swap_Total = Swap_Total;
        }
        
        public long getSwap_Used() {
            return Swap_Used;
        }
        
        public void setSwap_Used(long Swap_Used) {
            this.Swap_Used = Swap_Used;
        }
        
        public long getSwap_Free() {
            return Swap_Free;
        }
        
        public void setSwap_Free(long Swap_Free) {
            this.Swap_Free = Swap_Free;
        }
        
        public float getSwap_PercentUsed() {
            return Swap_PercentUsed;
        }
        
        public void setSwap_PercentUsed(float Swap_PercentUsed) {
            this.Swap_PercentUsed = Swap_PercentUsed;
        }
    }
    
    public class MountData {

        private String FileSystem;
        private long K_blocks;
        private long Used;
        private long Available;
        private float Use_Percent;
        private String Mounted_On;
        
        public MountData(String FileSystem, long K_blocks, long Used, long Available, float Use_Percent, String Mounted_On) {
            this.FileSystem = FileSystem;
            this.K_blocks = K_blocks;
            this.Used = Used;
            this.Available = Available;
            this.Use_Percent = Use_Percent;
            this.Mounted_On = Mounted_On;
        }
        
        public String getHTMLTableHeaderRow() {
            return "<tr><th>Use_Percent</th><th>K_blocks</th><th>Available</th><th>Used</th><th>Mounted_On</th><th>FileSystem</th></tr>";
        }
        
        public String getHTML_AsRow(float caution, float warning, float danger, boolean exceptionsOnly) {
            if (exceptionsOnly && Use_Percent < caution) {
                return "";
            }
            return "<tr>"
                    + "<td style=color:"
                    + (Use_Percent >= danger ? "red" : (Use_Percent >= warning ? "orange" : (Use_Percent >= caution ? "cyan" : "black")))
                    + Use_Percent + "</td>"
                    + "<td>" + K_blocks + "</td>"
                    + "<td>" + Available + "</td>"
                    + "<td>" + Used + "</td>"
                    + "<td>" + Mounted_On + "</td>"
                    + "<td>" + FileSystem + "</td>"
                    + "</tr>";
        }
        
        public String getFileSystem() {
            return FileSystem;
        }
        
        public void setFileSystem(String FileSystem) {
            this.FileSystem = FileSystem;
        }
        
        public long getK_blocks() {
            return K_blocks;
        }
        
        public void setK_blocks(long K_blocks) {
            this.K_blocks = K_blocks;
        }
        
        public long getUsed() {
            return Used;
        }
        
        public void setUsed(long Used) {
            this.Used = Used;
        }
        
        public long getAvailable() {
            return Available;
        }
        
        public void setAvailable(long Available) {
            this.Available = Available;
        }
        
        public float getUse_Percent() {
            return Use_Percent;
        }
        
        public void setUse_Percent(float Use_Percent) {
            this.Use_Percent = Use_Percent;
        }
        
        public String getMounted_On() {
            return Mounted_On;
        }
        
        public void setMounted_On(String Mounted_On) {
            this.Mounted_On = Mounted_On;
        }
    }
    
    public class ServerData {

        private String Server;
        private String Env;
        private String DC;
        private String Usage;
        private DiskSpaceData DiskData;
        private MemoryData Memory;
        private CPUData CPU;
        
        public ServerData(String Server, String Env, String DC, String Usage, DiskSpaceData DiskData, MemoryData Memory, CPUData CPU) {
            this.Server = Server;
            this.Env = Env;
            this.DC = DC;
            this.Usage = Usage;
            this.DiskData = DiskData;
            this.Memory = Memory;
            this.CPU = CPU;
        }
        
        public ServerData(String Server, String Env, String DC, String Usage) {
            this.Server = Server;
            this.Env = Env;
            this.DC = DC;
            this.Usage = Usage;
            DiskData = new DiskSpaceData();
        }
        
        public String getServer() {
            return Server;
        }
        
        public void setServer(String Server) {
            this.Server = Server;
        }
        
        public DiskSpaceData getDiskData() {
            return DiskData;
        }
        
        public void setDiskData(DiskSpaceData DiskData) {
            this.DiskData = DiskData;
        }
        
        public void add_MountData(String FileSystem, long K_blocks, long Used, long Available, float Use_Percent, String Mounted_On) {
            DiskData.addMountData(new MountData(FileSystem, K_blocks, Used, Available, Use_Percent, Mounted_On));
        }

        /*public String get_HTML_AsTable(float caution,float warning,float danger,boolean exceptionsOnly)
    {
        return "<tr><th>Server</th><th>Memory</th><th>CPU</th><th>Disk Space</th></tr>"
                + "<tr>" + "<td>" + Server + "</td>" + "<td>" + MemoryUsed_Percent + "</td>" + "<td>" + CPUUsed_Percent + "</td>" + "<td>" + DiskData.getHTML_AsTable(caution, warning, danger, exceptionsOnly) + "</td>" + "</tr>";
    }*/
        public MemoryData getMemory() {
            return Memory;
        }
        
        public void setMemory(MemoryData Memory) {
            this.Memory = Memory;
        }
        
        public CPUData getCPU() {
            return CPU;
        }
        
        public void setCPU(CPUData CPU) {
            this.CPU = CPU;
        }
        
        public String getEnv() {
            return Env;
        }
        
        public void setEnv(String Env) {
            this.Env = Env;
        }
        
        public String getDC() {
            return DC;
        }
        
        public void setDC(String DC) {
            this.DC = DC;
        }
        
        public String getUsage() {
            return Usage;
        }
        
        public void setUsage(String Usage) {
            this.Usage = Usage;
        }
    }
    
    public enum df_Columns {
        Filesystem(0),
        K_blocks(1),
        Used(2),
        Available(3),
        Use_Percent(4),
        Mountedon(5);
        
        private final int value;
        
        private df_Columns(int value) {
            this.value = value;
        }
        
        public int getValue() {
            return value;
        }
    }
}
