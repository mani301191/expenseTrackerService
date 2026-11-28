/* Copyright (C) 2021 Manikandan Narasimhan - All Rights Reserved
 * You may use, distribute and modify this code.
 */
package com.audit.myexpense.model;

import com.audit.myexpense.util.ExpenseCommonUtil;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.Date;

/**
 * Stores an uploaded document/attachment (metadata + raw bytes) in MongoDB.
 *
 * @author Manikandan Narasimhan
 *
 */
@Document(collection = "myDocuments")
public class DocumentDetail {

    @Id
    @JsonProperty("documentId")
    public String documentId;

    @JsonProperty("fileName")
    public String fileName;

    @JsonProperty("contentType")
    public String contentType;

    @JsonProperty("fileSize")
    public long fileSize;

    /**
     * Free text keywords used by the search feature (comma separated).
     */
    @JsonProperty("keywords")
    public String keywords;

    @JsonProperty("uploadedDate")
    public String uploadedDate;

    /**
     * Raw file bytes. Ignored while serialising the list/metadata responses,
     * it is only streamed back by the download/preview endpoints.
     */
    @JsonIgnore
    public byte[] fileData;

    public DocumentDetail() {
        super();
    }

    public DocumentDetail(String fileName, String contentType, long fileSize, byte[] fileData) {
        this.fileName = fileName;
        this.contentType = contentType;
        this.fileSize = fileSize;
        this.fileData = fileData;
        this.uploadedDate = ExpenseCommonUtil.formattedDate(new Date());
    }
}
