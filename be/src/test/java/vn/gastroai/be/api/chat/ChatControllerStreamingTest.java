package vn.gastroai.be.api.chat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import vn.gastroai.be.application.chat.ChatAttachmentProcessor;
import vn.gastroai.be.application.chat.ChatHistoryService;
import vn.gastroai.be.application.chat.ChatService;
import vn.gastroai.be.application.rag.StreamingRagQueryService;
import vn.gastroai.be.application.triage.TriageAlertService;
import vn.gastroai.be.application.support.ResourceNotFoundException;
import vn.gastroai.be.config.SecurityConfig;
import vn.gastroai.be.domain.triage.TriageResult;
import vn.gastroai.be.infrastructure.ai.ImagePart;
import vn.gastroai.be.infrastructure.persistence.postgres.PatientRepository;
import vn.gastroai.be.infrastructure.persistence.postgres.RevokedTokenRepository;
import vn.gastroai.be.infrastructure.security.JwtService;

import java.util.List;
import java.util.function.Consumer;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ChatController.class)
@Import(SecurityConfig.class)
class ChatControllerStreamingTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ChatService chatService;

    @MockitoBean
    private ChatHistoryService chatHistoryService;

    @MockitoBean
    private StreamingRagQueryService streamingRagQueryService;

    @MockitoBean
    private TriageAlertService triageAlertService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private PatientRepository patientRepository;

    @MockitoBean
    private RevokedTokenRepository revokedTokenRepository;

    @MockitoBean
    private ChatAttachmentProcessor attachmentProcessor;

    @BeforeEach
    void persistQuestionBeforeGeneration() {
        when(chatHistoryService.startExchange(anyLong(), any(), anyString(), anyString(), any()))
                .thenReturn(new ChatHistoryService.StartedExchange(
                        new ChatHistoryService.SavedExchange(5L, 8L, 9L), "replying", "", true,
                        List.of(), List.of(), false, List.of()));
    }

    @Test
    @WithMockUser(username = "1", roles = "PATIENT")
    void streamMessagePublishesTriageAlertWhenEmergencyDetected() throws Exception {
        stubStreamAnswer(true, List.of("DAU_BUNG_CAP_TINH"));
        when(triageAlertService.createAndPublish(
                eq(1L), isNull(),
                eq("Toi bi dau bung du doi qua"), eq(List.of("DAU_BUNG_CAP_TINH"))))
                .thenReturn(42L);
        when(chatHistoryService.saveExchange(anyLong(), any(), anyString(), any(), anyBoolean(), any()))
                .thenReturn(new ChatHistoryService.SavedExchange(5L, 8L, 9L));

        MvcResult mvcResult = mockMvc.perform(post("/api/v1/chat/messages/stream")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"Toi bi dau bung du doi qua\"}"))
                .andExpect(request().asyncStarted())
                .andReturn();

        mvcResult.getAsyncResult();

        mockMvc.perform(asyncDispatch(mvcResult))
                .andExpect(status().isOk());

        // UC0067(va) - canh bao phai duoc gui NGAY (sessionId/messageId van null luc nay),
        // roi linkConversation() gan id that (42) voi messageId tu SavedExchange.
        verify(triageAlertService, timeout(2000)).createAndPublish(
                eq(1L), isNull(),
                eq("Toi bi dau bung du doi qua"), eq(List.of("DAU_BUNG_CAP_TINH")));
        verify(triageAlertService, timeout(2000)).linkConversation(eq(42L), eq(9L));
    }

    @Test
    @WithMockUser(username = "1", roles = "PATIENT")
    void streamMessageDoesNotPublishWhenNoEmergencyDetected() throws Exception {
        stubStreamAnswer(false, List.of());

        MvcResult mvcResult = mockMvc.perform(post("/api/v1/chat/messages/stream")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"Lam sao de giam dau bung?\"}"))
                .andExpect(request().asyncStarted())
                .andReturn();

        mvcResult.getAsyncResult();

        mockMvc.perform(asyncDispatch(mvcResult))
                .andExpect(status().isOk());

        verify(triageAlertService, never()).createAndPublish(any(), any(), any(), any());
        verify(triageAlertService, never()).linkConversation(any(), any());
    }

    @Test
    @WithMockUser(username = "1", roles = "PATIENT")
    void streamMessageWithAttachmentsPassesImagesAndLinksThemAfterSave() throws Exception {
        List<ImagePart> images = List.of(new ImagePart("image/png", "AQID"));
        ChatAttachmentProcessor.ProcessedAttachments processed = new ChatAttachmentProcessor.ProcessedAttachments(
                List.of(new ChatAttachmentProcessor.AttachmentResult("x.png", "anh.png", "image/png", 3)),
                images,
                "");
        when(attachmentProcessor.process(any())).thenReturn(processed);
        stubStreamAnswerWithAttachments(true, List.of("DAU_BUNG_CAP_TINH"));
        when(triageAlertService.createAndPublish(
                eq(1L), isNull(),
                eq("Toi bi dau bung du doi qua"), eq(List.of("DAU_BUNG_CAP_TINH"))))
                .thenReturn(42L);
        when(chatHistoryService.saveExchange(anyLong(), any(), anyString(), any(), anyBoolean(), any()))
                .thenReturn(new ChatHistoryService.SavedExchange(5L, 8L, 9L));

        MvcResult mvcResult = mockMvc.perform(multipart("/api/v1/chat/messages/stream-with-attachments")
                        .file(new MockMultipartFile("files", "anh.png", "image/png", new byte[]{1, 2, 3}))
                        .file(new MockMultipartFile("request", "", "application/json",
                                "{\"content\":\"Toi bi dau bung du doi qua\"}".getBytes()))
                        .with(csrf())
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted())
                .andReturn();

        mvcResult.getAsyncResult();

        mockMvc.perform(asyncDispatch(mvcResult))
                .andExpect(status().isOk());

        verify(streamingRagQueryService, timeout(2000))
                .streamAnswer(anyString(), eq(images), anyString(), any(), any(), any());
        verify(chatHistoryService, timeout(2000)).startExchange(eq(1L), any(), anyString(), anyString(), eq(processed.attachments()));
        verify(triageAlertService, timeout(2000)).linkConversation(eq(42L), eq(9L));
        verify(attachmentProcessor, never()).discard(any());
    }

    @Test
    @WithMockUser(username = "1", roles = "PATIENT")
    void streamMessageWithAttachmentsRetainsSubmittedFilesWhenStreamingFails() throws Exception {
        List<ImagePart> images = List.of(new ImagePart("image/png", "AQID"));
        ChatAttachmentProcessor.ProcessedAttachments processed = new ChatAttachmentProcessor.ProcessedAttachments(
                List.of(new ChatAttachmentProcessor.AttachmentResult("x.png", "anh.png", "image/png", 3)),
                images,
                "");
        when(attachmentProcessor.process(any())).thenReturn(processed);
        when(streamingRagQueryService.streamAnswer(anyString(), eq(images), anyString(), any(), any(), any()))
                .thenThrow(new RuntimeException("Gemini loi gia lap"));

        MvcResult mvcResult = mockMvc.perform(multipart("/api/v1/chat/messages/stream-with-attachments")
                        .file(new MockMultipartFile("files", "anh.png", "image/png", new byte[]{1, 2, 3}))
                        .file(new MockMultipartFile("request", "", "application/json",
                                "{\"content\":\"Toi bi dau bung du doi qua\"}".getBytes()))
                        .with(csrf())
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted())
                .andReturn();

        mvcResult.getAsyncResult();

        mockMvc.perform(asyncDispatch(mvcResult))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("event:error")));

        verify(attachmentProcessor, never()).discard(eq(processed.attachments()));
        verify(chatHistoryService, timeout(2000)).finishExchange(eq(9L), any(), eq("failed"), anyBoolean(), any());
    }

    @Test
    @WithMockUser(username = "1", roles = "PATIENT")
    void streamMessageCompletesCleanlyWithErrorEventWhenStreamingFails() throws Exception {
        when(streamingRagQueryService.streamAnswer(anyString(), any(), any(), any(), any(), any()))
                .thenThrow(new RuntimeException("503 Service Unavailable"));

        MvcResult mvcResult = mockMvc.perform(post("/api/v1/chat/messages/stream")
                        .with(csrf())
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"Toi bi dau bung\"}"))
                .andExpect(request().asyncStarted())
                .andReturn();

        mvcResult.getAsyncResult();

        mockMvc.perform(asyncDispatch(mvcResult))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("event:error")))
                .andExpect(content().string(containsString("Khong the nhan duoc cau tra loi tu AI")));
    }

    @Test
    @WithMockUser(username = "1", roles = "PATIENT")
    void streamMessageRejectsForeignSessionBeforeCallingAi() throws Exception {
        when(chatHistoryService.getOwnedSession(1L, 999L))
                .thenThrow(new ResourceNotFoundException("Khong tim thay phien chat hoac ban khong co quyen truy cap"));

        mockMvc.perform(post("/api/v1/chat/messages/stream")
                        .with(csrf())
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"Xin chao\",\"sessionId\":999}"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.message").value("Khong tim thay phien chat hoac ban khong co quyen truy cap"));

        verify(streamingRagQueryService, never()).streamAnswer(anyString(), any(), any(), any(), any(), any());
    }

    // BUG-06: FE luon gui "Accept: text/event-stream" (chat.ts). Loi validation van phai tra
    // JSON co message tieng Viet, khong duoc tra 400 body rong.
    @Test
    @WithMockUser(username = "1", roles = "PATIENT")
    void streamMessageReturnsJsonErrorWhenContentIsBlank() throws Exception {
        mockMvc.perform(post("/api/v1/chat/messages/stream")
                        .with(csrf())
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.message").value("Vui lòng nhập nội dung tin nhắn"));
    }

    @Test
    @WithMockUser(username = "1", roles = "PATIENT")
    void streamMessageReturnsJsonErrorWhenContentIsTooLong() throws Exception {
        String tooLong = "a".repeat(1001);
        mockMvc.perform(post("/api/v1/chat/messages/stream")
                        .with(csrf())
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"" + tooLong + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.message").value("Nội dung tối đa 1000 ký tự"));
    }

    // Goi khong kem Accept (hoac */*) cung nhan cung cau loi, khong co tien to "content:".
    @Test
    @WithMockUser(username = "1", roles = "PATIENT")
    void streamMessageReturnsSameJsonErrorWithoutAcceptHeader() throws Exception {
        mockMvc.perform(post("/api/v1/chat/messages/stream")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.message").value("Vui lòng nhập nội dung tin nhắn"));
    }

    @Test
    @WithMockUser(username = "1", roles = "PATIENT")
    void streamMessageWithAttachmentsReturnsJsonErrorWhenContentIsBlank() throws Exception {
        mockMvc.perform(multipart("/api/v1/chat/messages/stream-with-attachments")
                        .file(new MockMultipartFile("request", "", "application/json",
                                "{\"content\":\"\"}".getBytes()))
                        .with(csrf())
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.message").value("Vui lòng nhập nội dung tin nhắn"));
    }

    @Test
    @WithMockUser(username = "1", roles = "PATIENT")
    void streamMessageWithAttachmentsReturnsJsonErrorWhenFileRejected() throws Exception {
        when(attachmentProcessor.process(any()))
                .thenThrow(new IllegalArgumentException("File dinh kem khong dung dinh dang"));

        mockMvc.perform(multipart("/api/v1/chat/messages/stream-with-attachments")
                        .file(new MockMultipartFile("files", "a.exe", "application/octet-stream", new byte[]{1}))
                        .file(new MockMultipartFile("request", "", "application/json",
                                "{\"content\":\"Xem giup file nay\"}".getBytes()))
                        .with(csrf())
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.message").value("File dinh kem khong dung dinh dang"));
    }

    // Bo produces khong duoc lam mat Content-Type cua luong SSE thanh cong.
    @Test
    @WithMockUser(username = "1", roles = "PATIENT")
    void streamMessageStillRespondsAsEventStream() throws Exception {
        stubStreamAnswer(false, List.of());
        when(chatHistoryService.saveExchange(anyLong(), any(), anyString(), any(), anyBoolean(), any()))
                .thenReturn(new ChatHistoryService.SavedExchange(5L, 8L, 9L));

        MvcResult mvcResult = mockMvc.perform(post("/api/v1/chat/messages/stream")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .content("{\"content\":\"Toi bi day hoi\"}"))
                .andExpect(request().asyncStarted())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andReturn();

        mvcResult.getAsyncResult();
        mockMvc.perform(asyncDispatch(mvcResult)).andExpect(status().isOk());
    }


    @Test
    @WithMockUser(username = "1", roles = "PATIENT")
    void newQuestionInterruptsOldWorkerAndPersistsPartialAnswer() throws Exception {
        var oldStarted = new java.util.concurrent.CountDownLatch(1);
        when(chatHistoryService.startExchange(anyLong(), any(), anyString(), anyString(), any()))
                .thenAnswer(call -> new ChatHistoryService.StartedExchange(
                        new ChatHistoryService.SavedExchange(5L, "A".equals(call.getArgument(2)) ? 8L : 10L,
                                "A".equals(call.getArgument(2)) ? 9L : 11L),
                        "replying", "", true, List.of(), List.of(), false, List.of()));
        when(streamingRagQueryService.streamAnswer(anyString(), any(), any(), any(), any(), any()))
                .thenAnswer(call -> {
                    Consumer<String> token = call.getArgument(4);
                    if ("old question".equals(call.getArgument(0))) {
                        token.accept("partial answer");
                        oldStarted.countDown();
                        new java.util.concurrent.CountDownLatch(1).await(10, java.util.concurrent.TimeUnit.SECONDS);
                        vn.gastroai.be.application.chat.GenerationCancellation.checkpoint();
                    }
                    token.accept("new answer");
                    return new StreamingRagQueryService.StreamingResult("new answer", List.of(), List.of(), false, List.of());
                });
        MvcResult old = mockMvc.perform(post("/api/v1/chat/messages/stream").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("""
                {"content":"old question","sessionId":5,"clientRequestId":"A","clientConversationId":"rapid","sequence":1}
                """)).andExpect(request().asyncStarted()).andReturn();
        org.junit.jupiter.api.Assertions.assertTrue(oldStarted.await(2, java.util.concurrent.TimeUnit.SECONDS));
        MvcResult next = mockMvc.perform(post("/api/v1/chat/messages/stream").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("""
                {"content":"new question","sessionId":5,"clientRequestId":"B","clientConversationId":"rapid","sequence":2,"supersedesRequestId":"A"}
                """)).andExpect(request().asyncStarted()).andReturn();
        next.getAsyncResult(3000);
        old.getAsyncResult(3000);
        mockMvc.perform(asyncDispatch(old)).andExpect(content().string(containsString("\"status\":\"stopped\"")));
        mockMvc.perform(asyncDispatch(next)).andExpect(content().string(containsString("new answer")));
        verify(chatHistoryService).finishExchange(eq(9L), org.mockito.ArgumentMatchers.argThat(a -> a.answer().equals("partial answer")), eq("stopped"), eq(false), eq(List.of()));
        verify(chatHistoryService).finishExchange(eq(11L), any(), eq("sent"), eq(false), eq(List.of()));
    }

    @Test
    @WithMockUser(username = "1", roles = "PATIENT")
    void cancelBeforeRequestArrivesDoesNotStartAi() throws Exception {
        mockMvc.perform(post("/api/v1/chat/messages/cancel").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"clientRequestId\":\"early-cancel\"}"))
                .andExpect(status().isOk());
        MvcResult result = mockMvc.perform(post("/api/v1/chat/messages/stream").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"question\",\"clientRequestId\":\"early-cancel\"}"))
                .andExpect(request().asyncStarted()).andReturn();
        result.getAsyncResult();
        mockMvc.perform(asyncDispatch(result)).andExpect(content().string(containsString("event:cancelled")));
        verify(streamingRagQueryService, never()).streamAnswer(anyString(), any(), any(), any(), any(), any());
    }

    private void stubStreamAnswer(boolean emergency, List<String> matchedGroups) {
        TriageResult triageResult = new TriageResult(emergency, matchedGroups);
        when(streamingRagQueryService.streamAnswer(anyString(), any(), any(), any(), any(), any())).thenAnswer(invocation -> {
            Consumer<String> onToken = invocation.getArgument(4);
            Consumer<TriageResult> onTriageChecked = invocation.getArgument(5);

            onTriageChecked.accept(triageResult);
            onToken.accept("Ban nen theo doi trieu chung.");

            return new StreamingRagQueryService.StreamingResult(
                    "Ban nen theo doi trieu chung.",
                    List.of(),
                    List.of(),
                    emergency,
                    matchedGroups);
        });
    }

    private void stubStreamAnswerWithAttachments(boolean emergency, List<String> matchedGroups) {
        TriageResult triageResult = new TriageResult(emergency, matchedGroups);
        when(streamingRagQueryService.streamAnswer(anyString(), any(), any(), any(), any(), any())).thenAnswer(invocation -> {
            Consumer<String> onToken = invocation.getArgument(4);
            Consumer<TriageResult> onTriageChecked = invocation.getArgument(5);

            onTriageChecked.accept(triageResult);
            onToken.accept("Day la mo ta anh.");

            return new StreamingRagQueryService.StreamingResult(
                    "Day la mo ta anh.",
                    List.of(),
                    List.of(),
                    emergency,
                    matchedGroups);
        });
    }
}