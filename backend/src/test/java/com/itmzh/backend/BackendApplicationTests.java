package com.itmzh.backend;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.itmzh.backend.document.DocumentRepository;

@SpringBootTest(properties = {
        "spring.ai.deepseek.api-key=test-only-not-a-real-key",
        "spring.flyway.enabled=false",
        "spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration"
})
class BackendApplicationTests {
    @MockitoBean
    private com.itmzh.backend.folder.FolderRepository folderRepository;
    @MockitoBean
    private DocumentRepository documentRepository;

    @Test
    void contextLoads() {
    }

}
