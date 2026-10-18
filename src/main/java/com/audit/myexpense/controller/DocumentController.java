/* Copyright (C) 2021 Manikandan Narasimhan - All Rights Reserved
 * You may use, distribute and modify this code.
 */
package com.audit.myexpense.controller;

import com.audit.myexpense.model.DocumentDetail;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;

/**
 * Handles uploading, listing/searching, downloading and deleting of documents.
 * The raw file content is stored inside MongoDB (collection {@code myDocuments}).
 *
 * @author Manikandan Narasimhan
 *
 */
@CrossOrigin(origins = "http://localhost:4200")
@RestController
@RequestMapping("/api/document")
public class DocumentController {

    private static final long MAX_FILE_SIZE = 10L * 1024 * 1024;

    private final MongoTemplate mongoTemplate;

    public DocumentController(MongoTemplate mongoTemplate) {
        super();
        this.mongoTemplate = mongoTemplate;
    }

    /**
     * Upload a document. The file bytes along with the optional keywords are
     * persisted in MongoDB.
     *
     * @param file     the uploaded file (multipart field "file")
     * @param keywords optional comma separated keywords used for search
     * @return the stored document metadata
     */
    @PostMapping("/upload")
    public ResponseEntity<?> uploadDocument(@RequestParam("file") MultipartFile file,
                                            @RequestParam(value = "keywords", required = false) String keywords) {
        if (file == null || file.isEmpty()) {
            return ResponseEntity.badRequest().body("No file uploaded or file is empty.");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            return ResponseEntity.badRequest()
                    .body("File too large. Maximum allowed size is " + (MAX_FILE_SIZE / (1024 * 1024)) + " MB.");
        }
        try {
            DocumentDetail document = new DocumentDetail(file.getOriginalFilename(),
                    file.getContentType() != null ? file.getContentType() : MediaType.APPLICATION_OCTET_STREAM_VALUE,
                    file.getSize(),
                    file.getBytes());
            document.documentId = UUID.randomUUID().toString();
            document.keywords = keywords;
            mongoTemplate.insert(document, "myDocuments");
            return ResponseEntity.ok(document);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Error uploading document: " + e.getMessage());
        }
    }

    /**
     * List documents. When a keyword is supplied the result is filtered on file
     * name and keywords (case insensitive contains match).
     * The binary content is not returned, only metadata.
     *
     * @param keyword optional search keyword
     * @return list of matching documents sorted by newest first
     */
    @GetMapping("/documents")
    public List<DocumentDetail> fetchDocuments(@RequestParam(value = "keyword", required = false) String keyword) {
        Query query = new Query();
        if (keyword != null && !keyword.trim().isEmpty()) {
            String pattern = ".*" + java.util.regex.Pattern.quote(keyword.trim()) + ".*";
            query.addCriteria(new Criteria().orOperator(
                    Criteria.where("fileName").regex(pattern, "i"),
                    Criteria.where("keywords").regex(pattern, "i")));
        }
        query.with(Sort.by(Sort.Direction.DESC, "uploadedDate"));
        query.fields().exclude("fileData");
        return mongoTemplate.find(query, DocumentDetail.class, "myDocuments");
    }

    /**
     * @param documentId id
     * @return document metadata
     */
    @GetMapping("/{documentId}")
    public ResponseEntity<?> fetchDocument(@PathVariable("documentId") String documentId) {
        DocumentDetail document = mongoTemplate.findById(documentId, DocumentDetail.class, "myDocuments");
        if (document == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Document not found");
        }
        return ResponseEntity.ok(document);
    }

    /**
     * Download the document as an attachment.
     *
     * @param documentId id
     * @return file bytes
     */
    @GetMapping("/{documentId}/download")
    public ResponseEntity<?> downloadDocument(@PathVariable("documentId") String documentId) {
        return streamDocument(documentId, true);
    }

    /**
     * Stream the document inline. Used by the UI to render image previews.
     *
     * @param documentId id
     * @return file bytes
     */
    @GetMapping("/{documentId}/preview")
    public ResponseEntity<?> previewDocument(@PathVariable("documentId") String documentId) {
        return streamDocument(documentId, false);
    }

    /**
     * @param documentId id
     * @return success message
     */
    @DeleteMapping("/{documentId}")
    public Map<String, Object> deleteDocument(@PathVariable("documentId") String documentId) {
        Map<String, Object> body = new LinkedHashMap<>();
        DocumentDetail document = mongoTemplate.findById(documentId, DocumentDetail.class, "myDocuments");
        if (document != null) {
            mongoTemplate.remove(document, "myDocuments");
            body.put("message", "Document " + document.fileName + " deleted successfully");
        } else {
            body.put("message", documentId + " not found");
        }
        return body;
    }

    private ResponseEntity<?> streamDocument(String documentId, boolean asAttachment) {
        DocumentDetail document = mongoTemplate.findById(documentId, DocumentDetail.class, "myDocuments");
        if (document == null || document.fileData == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Document not found");
        }
        String contentType = document.contentType != null
                ? document.contentType
                : MediaType.APPLICATION_OCTET_STREAM_VALUE;
        String dispositionType = asAttachment ? "attachment" : "inline";
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(contentType));
        headers.setContentLength(document.fileData.length);
        headers.set(HttpHeaders.CONTENT_DISPOSITION,
                dispositionType + "; filename=\"" + safeFileName(document.fileName) + "\"");
        return new ResponseEntity<>(document.fileData, headers, HttpStatus.OK);
    }

    private String safeFileName(String fileName) {
        if (fileName == null || fileName.isEmpty()) {
            return "document";
        }
        return fileName.replace("\"", "");
    }
}
