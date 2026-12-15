package com.itmzh.backend.document;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix="studyhub.ocr")
public class OcrSettings {
    private boolean enabled=true;
    private String command="tesseract";
    private String languages="chi_sim+eng";
    private String tessdataDirectory="";
    private int dpi=240;
    private int pageTimeoutSeconds=30;
    private int documentTimeoutSeconds=300;
    private int maxPages=100;
    private long maxPixels=12_000_000;
    private long maxOutputBytes=1_048_576;
    public boolean isEnabled(){return enabled;} public void setEnabled(boolean v){enabled=v;}
    public String getCommand(){return command;} public void setCommand(String v){command=v;}
    public String getLanguages(){return languages;} public void setLanguages(String v){languages=v;}
    public String getTessdataDirectory(){return tessdataDirectory;} public void setTessdataDirectory(String v){tessdataDirectory=v;}
    public int getDpi(){return dpi;} public void setDpi(int v){dpi=v;}
    public int getPageTimeoutSeconds(){return pageTimeoutSeconds;} public void setPageTimeoutSeconds(int v){pageTimeoutSeconds=v;}
    public int getDocumentTimeoutSeconds(){return documentTimeoutSeconds;} public void setDocumentTimeoutSeconds(int v){documentTimeoutSeconds=v;}
    public int getMaxPages(){return maxPages;} public void setMaxPages(int v){maxPages=v;}
    public long getMaxPixels(){return maxPixels;} public void setMaxPixels(long v){maxPixels=v;}
    public long getMaxOutputBytes(){return maxOutputBytes;} public void setMaxOutputBytes(long v){maxOutputBytes=v;}
}
