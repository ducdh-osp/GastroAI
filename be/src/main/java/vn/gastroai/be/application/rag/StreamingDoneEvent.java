package vn.gastroai.be.application.rag;

import java.util.List;

public record StreamingDoneEvent(
        List<RagSource> sources,
        List<String> relatedQuestions,
        boolean emergency,
        List<String> matchedGroups,
        Long sessionId,
        Long assistantMessageId,
        String status
) {
    public StreamingDoneEvent(List<RagSource> sources, List<String> relatedQuestions, boolean emergency,
            List<String> matchedGroups, Long sessionId, Long assistantMessageId) {
        this(sources, relatedQuestions, emergency, matchedGroups, sessionId, assistantMessageId, "sent");
    }
}
