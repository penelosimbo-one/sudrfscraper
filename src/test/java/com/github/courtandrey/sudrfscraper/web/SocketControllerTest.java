package com.github.courtandrey.sudrfscraper.web;

import org.junit.jupiter.api.Test;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Progress goes out from the threads that read the courts, so a bad page connection must not stop them. */
class SocketControllerTest {
    private final MyWebSocketHandler handler = new MyWebSocketHandler();
    private final SocketController controller = new SocketController(handler);

    private WebSocketSession connect(String topic) {
        Map<String, Object> attributes = new HashMap<>();
        if (topic != null) attributes.put("topic", topic);
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getAttributes()).thenReturn(attributes);
        when(session.isOpen()).thenReturn(true);
        handler.afterConnectionEstablished(session);
        return session;
    }

    @Test
    void aConnectionThatHasNotChosenATopicIsSkipped() throws Exception {
        connect(null);
        WebSocketSession page = connect("logs");
        assertDoesNotThrow(() -> controller.handleLogsUpdate("court finished"));
        verify(page).sendMessage(new TextMessage("court finished"));
    }

    @Test
    void aConnectionThatBreaksIsDroppedAndTheOthersStillGetTheMessage() throws Exception {
        WebSocketSession broken = connect("logs");
        doThrow(new IllegalStateException("closed")).when(broken).sendMessage(any());
        WebSocketSession page = connect("logs");
        assertDoesNotThrow(() -> controller.handleLogsUpdate("court finished"));
        verify(page).sendMessage(new TextMessage("court finished"));
        assertFalse(handler.getSessions().contains(broken));
    }
}
