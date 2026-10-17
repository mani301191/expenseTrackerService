package com.audit.myexpense.controller;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Map;

import com.audit.myexpense.model.EventDetails;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link EventDetailController}.
 */
@ExtendWith(MockitoExtension.class)
class EventDetailControllerTest {

    @Mock
    private MongoTemplate mongoTemplate;

    @InjectMocks
    private EventDetailController controller;

    private static Date date(int year, int month, int day) {
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(year, month - 1, day);
        return calendar.getTime();
    }

    private static EventDetails event(String eventId, String detail) {
        EventDetails eventDetails = new EventDetails();
        eventDetails.eventId = eventId;
        eventDetails.eventDetail = detail;
        eventDetails.eventType = "Birthday";
        eventDetails.eventDate = date(2024, 5, 10);
        return eventDetails;
    }

    @Test
    void saveAssignsGeneratedIdAndInserts() {
        when(mongoTemplate.insert(any(EventDetails.class))).thenAnswer(invocation -> invocation.getArgument(0));

        EventDetails request = event(null, "John's birthday");
        EventDetails result = controller.saveEventDetail(request);

        assertThat(result.eventId).isNotBlank();
        verify(mongoTemplate).insert(request);
    }

    @Test
    void fetchReturnsAllEvents() {
        EventDetails stored = event("evt-1", "Anniversary");
        when(mongoTemplate.find(any(Query.class), eq(EventDetails.class)))
                .thenReturn(Arrays.asList(stored));

        assertThat(controller.fetchEventDetails()).containsExactly(stored);
    }

    @Test
    void deleteRemovesExistingEvent() {
        EventDetails stored = event("evt-1", "Wedding anniversary");
        when(mongoTemplate.findById("evt-1", EventDetails.class)).thenReturn(stored);

        Map<String, Object> body = controller.deleteEvent("evt-1");

        verify(mongoTemplate).remove(stored);
        String message = String.join(" ", body.values().stream().map(String::valueOf).toArray(String[]::new));
        assertThat(message).contains("Wedding anniversary").contains("deleted successfully");
    }

    @Test
    void deleteOfUnknownEventReportsNotFound() {
        when(mongoTemplate.findById("missing", EventDetails.class)).thenReturn(null);

        Map<String, Object> body = controller.deleteEvent("missing");

        verify(mongoTemplate, never()).remove(any(EventDetails.class));
        String message = String.join(" ", body.values().stream().map(String::valueOf).toArray(String[]::new));
        assertThat(message).contains("not found");
    }

    private static MockMultipartFile eventsFile(String content) {
        return new MockMultipartFile("file", "events.txt", "text/plain",
                content.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void uploadInsertsBirthdayAsYearlyAndHolidayAsOneTime() {
        when(mongoTemplate.findById(any(String.class), eq(EventDetails.class))).thenReturn(null);
        when(mongoTemplate.insert(any(EventDetails.class))).thenAnswer(invocation -> invocation.getArgument(0));
        String content = "100001779683942\u27591986-10-17\u2759Jeyyam Chinnah\u2759Birthday\u2759null\u275A\n"
                + "100000000000001\u27592026-01-26\u2759Republic Day\u2759Gazetted Holiday\u2759null\u275A\n";

        ResponseEntity<String> response = controller.uploadEvents(eventsFile(content));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).contains("2 inserted").contains("0 updated").contains("0 failed");

        ArgumentCaptor<EventDetails> captor = ArgumentCaptor.forClass(EventDetails.class);
        verify(mongoTemplate, times(2)).insert(captor.capture());
        List<EventDetails> inserted = new ArrayList<>(captor.getAllValues());
        assertThat(inserted).extracting(e -> e.eventId)
                .containsExactly("100001779683942", "100000000000001");
        assertThat(inserted.get(0).recurrence).isEqualTo("Yearly");
        assertThat(inserted.get(0).eventDetail).isEqualTo("Jeyyam Chinnah");
        assertThat(inserted.get(1).recurrence).isEqualTo("None");
    }

    @Test
    void uploadUpdatesExistingEventId() {
        when(mongoTemplate.findById("100001779683942", EventDetails.class)).thenReturn(event("100001779683942", "Old"));
        when(mongoTemplate.save(any(EventDetails.class))).thenAnswer(invocation -> invocation.getArgument(0));
        String content = "100001779683942\u27591986-10-17\u2759Jeyyam Chinnah\u2759Birthday\u2759null\u275A\n";

        ResponseEntity<String> response = controller.uploadEvents(eventsFile(content));

        assertThat(response.getBody()).contains("1 updated").contains("0 inserted");
        verify(mongoTemplate, never()).insert(any(EventDetails.class));
        verify(mongoTemplate).save(any(EventDetails.class));
    }

    @Test
    void uploadReportsMalformedLinesAndContinues() {
        when(mongoTemplate.findById(any(String.class), eq(EventDetails.class))).thenReturn(null);
        when(mongoTemplate.insert(any(EventDetails.class))).thenAnswer(invocation -> invocation.getArgument(0));
        String content = "100001779683942\u27591986-10-17\u275AShort\n"
                + "100000000000001\u2759not-a-date\u2759Republic Day\u2759Holiday\u2759null\u275A\n"
                + "100000000000002\u27592026-03-04\u2759Holi\u2759Holiday\u2759null\u275A\n";

        ResponseEntity<String> response = controller.uploadEvents(eventsFile(content));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).contains("1 inserted").contains("2 failed");
        assertThat(response.getBody()).contains("Line 1").contains("Line 2");
        verify(mongoTemplate, times(1)).insert(any(EventDetails.class));
    }

    @Test
    void uploadRejectsEmptyFile() {
        MockMultipartFile empty = new MockMultipartFile("file", "events.txt", "text/plain", new byte[0]);

        ResponseEntity<String> response = controller.uploadEvents(empty);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).contains("No file uploaded");
    }

    @Test
    void uploadGeneratesStableIdWhenEventIdIsMissing() {
        when(mongoTemplate.findById(any(String.class), eq(EventDetails.class))).thenReturn(null);
        when(mongoTemplate.insert(any(EventDetails.class))).thenAnswer(invocation -> invocation.getArgument(0));
        String content = "\u27592016-11-06\u2759wedding Anniversary\u2759Anniversary\u2759null\u275A\n";

        ResponseEntity<String> response = controller.uploadEvents(eventsFile(content));

        assertThat(response.getBody()).contains("1 inserted").contains("0 failed");
        ArgumentCaptor<EventDetails> captor = ArgumentCaptor.forClass(EventDetails.class);
        verify(mongoTemplate).insert(captor.capture());
        String generatedId = captor.getValue().eventId;
        assertThat(generatedId).isNotBlank();
        assertThat(captor.getValue().recurrence).isEqualTo("None");

        controller.uploadEvents(eventsFile(content));
        ArgumentCaptor<EventDetails> secondCaptor = ArgumentCaptor.forClass(EventDetails.class);
        verify(mongoTemplate, times(2)).insert(secondCaptor.capture());
        assertThat(secondCaptor.getAllValues().get(1).eventId).isEqualTo(generatedId);
    }
}
