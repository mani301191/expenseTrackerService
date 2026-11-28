package com.audit.myexpense.controller;

import com.audit.myexpense.model.EventDetails;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;

/**
 * @author Manikandan Narasimhan
 *
 */
@CrossOrigin(origins = "http://localhost:4200")
@RestController
@RequestMapping("/api/event")
public class EventDetailController {
    private static final String FIELD_SEPARATOR = "\u2759"; // ❙
    private static final String LINE_TERMINATOR = "\u275A"; // ❚
    private static final DateTimeFormatter EVENT_DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private final MongoTemplate mongoTemplate;

    public EventDetailController( MongoTemplate mongoTemplate) {
        super();
        this.mongoTemplate = mongoTemplate;
    }

    /**
     * @param eventDetails eventDetails
     * @return eventDetails
     */
    @PostMapping("/eventDetail")
    public EventDetails saveEventDetail(@Validated @RequestBody EventDetails eventDetails) {
        eventDetails.eventId = UUID.randomUUID().toString();
        return mongoTemplate.insert(eventDetails);
    }

    /**
     * @return List<CareerDetails>
     */
    @GetMapping("/eventDetail")
    public List<EventDetails> fetchEventDetails() {
        Query query = new Query();
        query.with(Sort.by(Sort.Direction.ASC, "eventDate"));
        return mongoTemplate.find(query, EventDetails.class);
    }

    /**
     * @param eventId eventId
     * @return Map<String, Object>
     */
    @DeleteMapping("/{eventId}")
    public Map<String, Object> deleteEvent(@PathVariable("eventId") String eventId) {
        Map<String, Object> body = new LinkedHashMap<>();
        EventDetails eventDetails =mongoTemplate.findById(eventId,EventDetails.class);
        if ( eventDetails!= null) {
            mongoTemplate.remove(eventDetails);
            body.put("message", eventDetails.eventDetail+" Record deleted successfully");
        } else {
            body.put("message", eventId + " not found");
        }
        return body;
    }

    /**
     * Upload birthdays and holidays from a text file.
     * Each line is {@code eventId❙eventDate❙eventDetail❙eventType❙recurrence❚} where the
     * date is {@code yyyy-MM-dd}. Birthdays are stored as recurring (Yearly), holidays as
     * one time events. Existing eventIds are updated so re-uploads are idempotent. When the
     * eventId is blank a stable id is derived from the date, type and detail.
     *
     * @param file uploaded text file
     * @return processing summary
     */
    @PostMapping("/uploadEvents")
    public ResponseEntity<String> uploadEvents(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            return ResponseEntity.badRequest().body("No file uploaded or file is empty.");
        }
        int inserted = 0;
        int updated = 0;
        int failed = 0;
        List<String> errors = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            int lineNumber = 0;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                String record = line.replace(LINE_TERMINATOR, "").trim();
                if (record.isEmpty()) {
                    continue;
                }
                String[] fields = record.split(FIELD_SEPARATOR, -1);
                if (fields.length < 5) {
                    failed++;
                    errors.add("Line " + lineNumber + ": expected 5 fields but found " + fields.length);
                    continue;
                }
                String eventId = fields[0].trim();
                String eventDateStr = fields[1].trim();
                String eventDetail = fields[2].trim();
                String eventType = fields[3].trim();
                if (eventType.isEmpty()) {
                    failed++;
                    errors.add("Line " + lineNumber + ": eventType is required");
                    continue;
                }
                LocalDate eventLocalDate;
                try {
                    eventLocalDate = LocalDate.parse(eventDateStr, EVENT_DATE_FORMATTER);
                } catch (DateTimeParseException e) {
                    failed++;
                    errors.add("Line " + lineNumber + ": invalid date '" + eventDateStr + "' (expected yyyy-MM-dd)");
                    continue;
                }
                if (eventId.isEmpty()) {
                    eventId = UUID.nameUUIDFromBytes(
                            (eventDateStr + "|" + eventType + "|" + eventDetail).getBytes(StandardCharsets.UTF_8))
                            .toString();
                }
                EventDetails eventDetails = new EventDetails();
                eventDetails.eventId = eventId;
                eventDetails.eventDate = Date.from(eventLocalDate.atStartOfDay(ZoneOffset.UTC).toInstant());
                eventDetails.eventDetail = eventDetail;
                eventDetails.eventType = eventType;
                eventDetails.recurrence = eventType.toLowerCase().contains("birthday") ? "Yearly" : "None";
                if (mongoTemplate.findById(eventId, EventDetails.class) != null) {
                    mongoTemplate.save(eventDetails);
                    updated++;
                } else {
                    mongoTemplate.insert(eventDetails);
                    inserted++;
                }
            }
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Error processing events: " + e.getMessage());
        }
        StringBuilder summary = new StringBuilder();
        summary.append("Events uploaded successfully! Processed ")
                .append(inserted + updated + failed)
                .append(" line(s): ")
                .append(inserted).append(" inserted, ")
                .append(updated).append(" updated, ")
                .append(failed).append(" failed.");
        if (!errors.isEmpty()) {
            summary.append(" ").append(String.join("; ", errors));
        }
        return ResponseEntity.ok(summary.toString());
    }

}
