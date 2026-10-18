package com.audit.myexpense.controller;

import java.util.Arrays;
import java.util.Map;

import com.audit.myexpense.model.DocumentDetail;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link DocumentController}.
 */
@ExtendWith(MockitoExtension.class)
class DocumentControllerTest {

    private static final String COLLECTION = "myDocuments";

    @Mock
    private MongoTemplate mongoTemplate;

    @InjectMocks
    private DocumentController controller;

    private static DocumentDetail document(String id, String name, byte[] bytes) {
        DocumentDetail detail = new DocumentDetail(name, "application/pdf", bytes.length, bytes);
        detail.documentId = id;
        detail.keywords = "kw";
        return detail;
    }

    @Test
    void uploadStoresFileMetadataAndBytes() {
        when(mongoTemplate.insert(any(DocumentDetail.class), eq(COLLECTION)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        MockMultipartFile file = new MockMultipartFile("file", "report.pdf", "application/pdf", "hello".getBytes());

        ResponseEntity<?> response = controller.uploadDocument(file, "finance,pdf");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        DocumentDetail body = (DocumentDetail) response.getBody();
        assertThat(body.documentId).isNotBlank();
        assertThat(body.fileName).isEqualTo("report.pdf");
        assertThat(body.keywords).isEqualTo("finance,pdf");
        assertThat(body.fileData).isEqualTo("hello".getBytes());
        verify(mongoTemplate).insert(any(DocumentDetail.class), eq(COLLECTION));
    }

    @Test
    void uploadRejectsEmptyFile() {
        MockMultipartFile file = new MockMultipartFile("file", "empty.pdf", "application/pdf", new byte[0]);

        ResponseEntity<?> response = controller.uploadDocument(file, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        verify(mongoTemplate, never()).insert(any(DocumentDetail.class), eq(COLLECTION));
    }

    @Test
    void uploadRejectsOversizedFile() {
        byte[] big = new byte[(10 * 1024 * 1024) + 1];
        MockMultipartFile file = new MockMultipartFile("file", "big.pdf", "application/pdf", big);

        ResponseEntity<?> response = controller.uploadDocument(file, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        verify(mongoTemplate, never()).insert(any(DocumentDetail.class), eq(COLLECTION));
    }

    @Test
    void fetchDocumentsWithoutKeywordReturnsAll() {
        DocumentDetail stored = document("d1", "a.pdf", "x".getBytes());
        when(mongoTemplate.find(any(Query.class), eq(DocumentDetail.class), eq(COLLECTION)))
                .thenReturn(Arrays.asList(stored));

        assertThat(controller.fetchDocuments(null)).containsExactly(stored);
    }

    @Test
    void fetchDocumentsWithKeywordStillDelegatesToFind() {
        when(mongoTemplate.find(any(Query.class), eq(DocumentDetail.class), eq(COLLECTION)))
                .thenReturn(Arrays.asList());

        assertThat(controller.fetchDocuments("invoice")).isEmpty();
        verify(mongoTemplate).find(any(Query.class), eq(DocumentDetail.class), eq(COLLECTION));
    }

    @Test
    void fetchDocumentReturnsMetadataWhenFound() {
        DocumentDetail stored = document("d1", "a.pdf", "x".getBytes());
        when(mongoTemplate.findById("d1", DocumentDetail.class, COLLECTION)).thenReturn(stored);

        ResponseEntity<?> response = controller.fetchDocument("d1");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isEqualTo(stored);
    }

    @Test
    void fetchDocumentReturnsNotFoundWhenMissing() {
        when(mongoTemplate.findById("missing", DocumentDetail.class, COLLECTION)).thenReturn(null);

        ResponseEntity<?> response = controller.fetchDocument("missing");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void downloadStreamsFileAsAttachment() {
        DocumentDetail stored = document("d1", "a.pdf", "bytes".getBytes());
        when(mongoTemplate.findById("d1", DocumentDetail.class, COLLECTION)).thenReturn(stored);

        ResponseEntity<?> response = controller.downloadDocument("d1");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getFirst("Content-Disposition")).contains("attachment").contains("a.pdf");
        assertThat(response.getBody()).isEqualTo("bytes".getBytes());
    }

    @Test
    void previewStreamsFileInline() {
        DocumentDetail stored = document("d1", "a.png", "img".getBytes());
        when(mongoTemplate.findById("d1", DocumentDetail.class, COLLECTION)).thenReturn(stored);

        ResponseEntity<?> response = controller.previewDocument("d1");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getFirst("Content-Disposition")).contains("inline");
    }

    @Test
    void downloadReturnsNotFoundWhenMissing() {
        when(mongoTemplate.findById("missing", DocumentDetail.class, COLLECTION)).thenReturn(null);

        ResponseEntity<?> response = controller.downloadDocument("missing");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void deleteRemovesExistingDocument() {
        DocumentDetail stored = document("d1", "a.pdf", "x".getBytes());
        when(mongoTemplate.findById("d1", DocumentDetail.class, COLLECTION)).thenReturn(stored);

        Map<String, Object> body = controller.deleteDocument("d1");

        verify(mongoTemplate).remove(stored, COLLECTION);
        String message = String.join(" ", body.values().stream().map(String::valueOf).toArray(String[]::new));
        assertThat(message).contains("a.pdf").contains("deleted successfully");
    }

    @Test
    void deleteOfUnknownDocumentReportsNotFound() {
        when(mongoTemplate.findById("missing", DocumentDetail.class, COLLECTION)).thenReturn(null);

        Map<String, Object> body = controller.deleteDocument("missing");

        verify(mongoTemplate, never()).remove(any(DocumentDetail.class), eq(COLLECTION));
        String message = String.join(" ", body.values().stream().map(String::valueOf).toArray(String[]::new));
        assertThat(message).contains("not found");
    }
}
