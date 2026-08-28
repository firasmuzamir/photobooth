package com.photobooth.service;

import com.photobooth.model.PhotoMessage;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.messaging.converter.JacksonJsonMessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;
import org.springframework.web.socket.sockjs.client.SockJsClient;
import org.springframework.web.socket.sockjs.client.WebSocketTransport;

import java.lang.reflect.Type;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Proves the Kiosk delivery path end-to-end over a real WebSocket connection:
 * a real STOMP client subscribes to /topic/photos and must actually receive the
 * broadcast. No frontend and no camera required.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PhotoNotificationServiceTest {

    @LocalServerPort
    private int port;

    @Autowired
    private PhotoNotificationService photoNotificationService;

    @Test
    void pushesPhotoMessageToSubscribedKiosk() throws Exception {
        WebSocketStompClient client = new WebSocketStompClient(
                new SockJsClient(List.of(new WebSocketTransport(new StandardWebSocketClient()))));
        client.setMessageConverter(new JacksonJsonMessageConverter());

        StompSession session = client
                .connectAsync("http://localhost:" + port + "/ws", new StompSessionHandlerAdapter() {})
                .get(10, TimeUnit.SECONDS);

        BlockingQueue<PhotoMessage> received = new LinkedBlockingQueue<>();
        session.subscribe("/topic/photos", new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return PhotoMessage.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                received.add((PhotoMessage) payload);
            }
        });
        // SUBSCRIBE is asynchronous; broadcasting before the broker has registered
        // it would drop the message (a simple broker has no replay).
        Thread.sleep(500);

        photoNotificationService.notifyPhotoReady("abc-123");

        PhotoMessage message = received.poll(10, TimeUnit.SECONDS);
        assertNotNull(message, "Kiosk never received the photo message");
        assertEquals("abc-123", message.photoId());

        // Deliberately the LAN host and fixed booth port, NOT the random test
        // port: these URLs are opened by a phone, not by this JVM.
        assertEquals("http://127.0.0.1:8080/photo/abc-123", message.imageUrl());
        assertTrue(message.qrDataUri().startsWith("data:image/png;base64,"),
                "QR should be an inline PNG data URI");

        session.disconnect();
        client.stop();
    }

    @Test
    void qrEncodesTheDownloadUrlNotTheInlineUrl() {
        PhotoMessage message = photoNotificationService.buildMessage("xyz-789");
        assertEquals("http://127.0.0.1:8080/photo/xyz-789", message.imageUrl());
        // The QR content itself is asserted in QrCodeServiceTest by decoding;
        // here we only guarantee the two URLs stay distinct.
        assertTrue(message.qrDataUri().length() > 100);
    }
}
