package com.itmzh.backend.document;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.rendering.ImageType;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/** Local-only OCR; no shell invocation and no page content in logs. */
@Service
public class OcrService {
    private static final Logger log=LoggerFactory.getLogger(OcrService.class);
    private final OcrSettings settings;
    private final Semaphore slot=new Semaphore(1);
    public OcrService(OcrSettings settings){this.settings=settings;}

    public String recognize(PDDocument document,int pageIndex,long deadlineNanos) {
        validateSettings();
        Path temporary=null;Process process=null;boolean acquired=false;
        long started=System.nanoTime();
        try {
            acquired=slot.tryAcquire(1,TimeUnit.SECONDS);
            if(!acquired)throw error(HttpStatus.SERVICE_UNAVAILABLE,"OCR_BUSY","图片识别服务繁忙，请稍后重试");
            checkDeadline(deadlineNanos);
            var box=document.getPage(pageIndex).getCropBox();
            double width=Math.ceil(box.getWidth()*settings.getDpi()/72.0),height=Math.ceil(box.getHeight()*settings.getDpi()/72.0);
            if(!Double.isFinite(width*height)||width<1||height<1||width*height>settings.getMaxPixels())
                throw error(HttpStatus.UNPROCESSABLE_CONTENT,"OCR_IMAGE_TOO_LARGE","PDF 页面尺寸过大，无法安全识别，请缩小页面");
            Path tessdata=tessdataDirectory();
            if(tessdata!=null)for(String language:settings.getLanguages().split("\\+"))
                if(!Files.isRegularFile(tessdata.resolve(language+".traineddata")))
                    throw unavailable();
            temporary=Files.createTempDirectory("studyhub-ocr-");
            Path image=temporary.resolve("page.png"),output=temporary.resolve("result");
            var renderer=new PDFRenderer(document);renderer.setSubsamplingAllowed(true);
            var bitmap=renderer.renderImageWithDPI(pageIndex,settings.getDpi(),ImageType.GRAY);
            try {if(!ImageIO.write(bitmap,"PNG",image.toFile()))throw new IOException("PNG writer unavailable");}
            finally {bitmap.flush();}
            checkDeadline(deadlineNanos);
            var command=new ArrayList<>(List.of(executable(),image.toString(),output.toString(),"-l",settings.getLanguages(),
                "--oem","1","--psm","3","--dpi",Integer.toString(settings.getDpi())));
            if(tessdata!=null)command.addAll(List.of("--tessdata-dir",tessdata.toString()));
            var builder=new ProcessBuilder(command).redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD);
            builder.environment().put("OMP_THREAD_LIMIT","1");
            try {process=builder.start();}catch(IOException e){throw unavailable();}
            long timeout=Math.min(TimeUnit.SECONDS.toNanos(settings.getPageTimeoutSeconds()),deadlineNanos-System.nanoTime());
            if(timeout<=0 || !process.waitFor(timeout,TimeUnit.NANOSECONDS)) {
                stop(process);throw error(HttpStatus.GATEWAY_TIMEOUT,"OCR_TIMEOUT","图片识别超时，请减少页数或稍后重试");
            }
            if(process.exitValue()!=0)throw error(HttpStatus.BAD_GATEWAY,"OCR_FAILED","图片识别失败，请检查 Tesseract 与中英文语言包");
            Path text=temporary.resolve("result.txt");
            if(!Files.isRegularFile(text))throw error(HttpStatus.BAD_GATEWAY,"OCR_FAILED","图片识别未返回文字，请重试");
            if(Files.size(text)>settings.getMaxOutputBytes())
                throw error(HttpStatus.UNPROCESSABLE_CONTENT,"OCR_TEXT_TOO_LARGE","单页识别文字超过限制");
            String result=Files.readString(text,StandardCharsets.UTF_8).replace("\r\n","\n").replace('\r','\n').replace("\u0000","").strip();
            log.info("PDF OCR completed page={} characters={} durationMs={}",pageIndex+1,result.codePointCount(0,result.length()),(System.nanoTime()-started)/1_000_000);
            return result;
        } catch(InterruptedException e) {
            if(process!=null)stop(process);Thread.currentThread().interrupt();
            throw error(HttpStatus.SERVICE_UNAVAILABLE,"OCR_INTERRUPTED","图片识别已中断，请重试");
        } catch(IOException e) {
            throw error(HttpStatus.INTERNAL_SERVER_ERROR,"OCR_IO_ERROR","图片识别临时文件处理失败，请重试");
        } finally {
            if(process!=null && process.isAlive())stop(process);
            if(temporary!=null) {
                try(var paths=Files.walk(temporary)) {
                    for(Path file:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(file);
                }catch(IOException e){log.warn("OCR temporary cleanup failed type={}",e.getClass().getSimpleName());}
            }
            if(acquired)slot.release();
        }
    }
    private void stop(Process process) {
        process.destroyForcibly();
        try {process.waitFor(5,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}
    }
    private Path tessdataDirectory() {
        if(!settings.getTessdataDirectory().isBlank())return Path.of(settings.getTessdataDirectory()).toAbsolutePath();
        for(String candidate:List.of("data/ocr/tessdata","backend/data/ocr/tessdata")) {
            Path path=Path.of(candidate).toAbsolutePath();
            if(Files.isDirectory(path))return path;
        }
        return null; // Tesseract's system language directory (e.g. the container package).
    }
    private String executable() {
        if(!settings.getCommand().equals("tesseract"))return settings.getCommand();
        for(String candidate:List.of("/opt/homebrew/bin/tesseract","/usr/local/bin/tesseract"))
            if(Files.isExecutable(Path.of(candidate)))return candidate;
        return "tesseract";
    }
    private void validateSettings() {
        if(settings.getCommand().isBlank() || !settings.getLanguages().matches("[A-Za-z0-9_]+(\\+[A-Za-z0-9_]+)*")
            || settings.getDpi()<72 || settings.getDpi()>400 || settings.getPageTimeoutSeconds()<1
            || settings.getDocumentTimeoutSeconds()<1 || settings.getMaxPages()<1 || settings.getMaxPixels()<1 || settings.getMaxOutputBytes()<1)
            throw new IllegalStateException("OCR配置不合法");
    }
    private void checkDeadline(long deadline) {
        if(System.nanoTime()>=deadline)throw error(HttpStatus.GATEWAY_TIMEOUT,"OCR_TIMEOUT","文档图片识别超时，请拆分文档后重试");
    }
    private DocumentError unavailable(){return error(HttpStatus.SERVICE_UNAVAILABLE,"OCR_UNAVAILABLE","图片识别未就绪，请安装 Tesseract 并运行 python3 scripts/setup_ocr.py 下载语言包");}
    private DocumentError error(HttpStatus status,String code,String message){return new DocumentError(status,code,message);}
}
