package com.itmzh.backend.document;

import org.springframework.stereotype.Component;
import org.springframework.http.HttpStatus;
import org.apache.poi.poifs.filesystem.FileMagic;
import java.nio.file.Path;
import static com.itmzh.backend.document.DocumentData.*;

@Component
public class DocumentParser {
    private final PdfParser pdf;
    private final OfficeParser office;
    private final MarkdownParser markdown;
    public DocumentParser(PdfParser pdf,OfficeParser office,MarkdownParser markdown){this.pdf=pdf;this.office=office;this.markdown=markdown;}
    public void validate(Path path,DocumentFormat format,byte[] bytes){
        if(format==DocumentFormat.MD){markdown.validate(bytes);return;}
        boolean valid=format==DocumentFormat.PDF?bytes.length>=5&&bytes[0]=='%'&&bytes[1]=='P'&&bytes[2]=='D'&&bytes[3]=='F'&&bytes[4]=='-':
            bytes.length>=8&&FileMagic.valueOf(bytes)==(format.zipped()?FileMagic.OOXML:FileMagic.OLE2);
        if(!valid)throw new DocumentError(HttpStatus.UNSUPPORTED_MEDIA_TYPE,"DOCUMENT_TYPE_MISMATCH","文件内容与扩展名不一致");
        if(format==DocumentFormat.PDF)pdf.validate(path);else office.validate(path,format);
    }
    public ParsedDocument parse(Path path,DocumentFormat format){return switch(format){case PDF->pdf.parse(path);case MD->markdown.parse(path);default->office.parse(path,format);};}
}
