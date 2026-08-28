package com.photobooth.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Walks the booth queue over real HTTP: join → wait → advance → shoot → leave.
 * Runs in camera-simulation mode (see src/test/resources), so no Nikon is involved.
 */
@SpringBootTest
@AutoConfigureMockMvc
class BoothControllerTest {

    private static final String TICKET_HEADER = "X-Booth-Ticket";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private String takeTicket() throws Exception {
        String body = mockMvc.perform(post("/booth/queue"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("ticket").asText();
    }

    @Test
    void queueOrdersGuestsAndReportsHowManyAreAhead() throws Exception {
        mockMvc.perform(get("/booth/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.busy").value(false))
                .andExpect(jsonPath("$.waiting").value(0));

        // Guest A walks up to a free booth
        String a = takeTicket();
        mockMvc.perform(get("/booth/queue/" + a))
                .andExpect(jsonPath("$.ahead").value(0))
                .andExpect(jsonPath("$.yourTurn").value(true));

        // Guest B queues behind them
        String b = takeTicket();
        mockMvc.perform(get("/booth/queue/" + b))
                .andExpect(jsonPath("$.ahead").value(1))
                .andExpect(jsonPath("$.yourTurn").value(false));

        mockMvc.perform(get("/booth/status"))
                .andExpect(jsonPath("$.busy").value(true))
                .andExpect(jsonPath("$.waiting").value(1));

        // B cannot jump the queue and fire the camera
        mockMvc.perform(post("/booth/capture").header(TICKET_HEADER, b))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));

        // A can
        mockMvc.perform(post("/booth/capture").header(TICKET_HEADER, a))
                .andExpect(status().isAccepted());

        // A leaves; B is promoted to the front automatically
        mockMvc.perform(post("/booth/leave").header(TICKET_HEADER, a))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/booth/queue/" + b))
                .andExpect(jsonPath("$.ahead").value(0))
                .andExpect(jsonPath("$.yourTurn").value(true));
        mockMvc.perform(post("/booth/capture").header(TICKET_HEADER, b))
                .andExpect(status().isAccepted());

        mockMvc.perform(post("/booth/leave").header(TICKET_HEADER, b))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/booth/status"))
                .andExpect(jsonPath("$.busy").value(false));
    }

    @Test
    void expiredTicketReturns404SoThePhoneCanRejoin() throws Exception {
        mockMvc.perform(get("/booth/queue/not-a-real-ticket"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void captureWithoutTicketHeaderIsRejected() throws Exception {
        mockMvc.perform(post("/booth/capture"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }
}
