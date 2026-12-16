package vn.gastroai.be.application.evaluation;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.gastroai.be.application.evaluation.RagEvaluationService.RagEvaluationReport;
import vn.gastroai.be.infrastructure.ai.GeminiEmbeddingClient;
import vn.gastroai.be.infrastructure.rag.EmbeddingStore;
import vn.gastroai.be.infrastructure.rag.SimilarChunk;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("UC0037: RAG Retrieval Accuracy Evaluation Tests")
class RagEvaluationServiceTest {

    private GeminiEmbeddingClient embeddingClient;
    private EmbeddingStore embeddingStore;
    private DataSource dataSource;
    private RagEvaluationService evaluationService;

    @BeforeEach
    void setUp() throws Exception {
        embeddingClient = mock(GeminiEmbeddingClient.class);
        embeddingStore = mock(EmbeddingStore.class);
        dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);

        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metaData);

        evaluationService = new RagEvaluationService(embeddingClient, embeddingStore, dataSource);
    }

    @Test
    @DisplayName("Evaluate with mock vector retrieval successfully computes HitRate, MRR, Precision and Recall")
    void testVectorEvaluationMetrics() {
        float[] vector = new float[]{0.1f, 0.2f};
        when(embeddingClient.embed(anyString())).thenReturn(vector);

        // Giả lập kết quả tìm kiếm top-5 cho mỗi query: chunk đầu tiên khớp tài liệu kỳ vọng
        when(embeddingStore.findTopK(any(), anyInt())).thenAnswer(invocation -> {
            return List.of(
                    new SimilarChunk(101L, 1L, "01-trao-nguoc-da-day-thuc-quan.pdf",
                            "Tài liệu về trào ngược dạ dày thực quản GERD", 0.15, null),
                    new SimilarChunk(102L, 2L, "02-viem-loet-da-day-ta-trang-hp.pdf",
                            "Tài liệu về viêm loét dạ dày tá tràng và HP", 0.35, null)
            );
        });

        RagEvaluationReport report = evaluationService.evaluate(5);

        assertNotNull(report);
        assertEquals(RagEvaluationService.BENCHMARK_QUERIES.size(), report.totalQueries());
        assertEquals(5, report.topK());
        assertEquals("VECTOR", report.retrievalMode());
        assertEquals("DATABASE", report.dataSource());
        assertNull(report.warning());
        assertTrue(report.hitCountAt1() >= 1, "Should have at least 1 hit at top 1");
        assertTrue(report.hitRateAt1() > 0.0);
        assertTrue(report.mrr() > 0.0);
        // pgvector cosine distance 0.15 -> cosine similarity = 1.0 - 0.15 = 0.85
        assertEquals(0.85, report.averageSimilarity(), 1e-4);
        assertEquals(0, report.totalDocuments());
        assertTrue(report.totalQueries() >= 30, "Expanded benchmark should cover both core and newly ingested docs");
        assertNotNull(report.queryResults());
        assertEquals(report.totalQueries(), report.queryResults().size());
    }

    @Test
    @DisplayName("Evaluate returns NO_DATA and SIMULATED dataSource when database has no chunks")
    void testNoDataWhenDbIsEmpty() {
        when(embeddingClient.embed(anyString())).thenThrow(new RuntimeException("Gemini API key not configured or quota exceeded"));

        RagEvaluationReport report = evaluationService.evaluate(5);

        assertNotNull(report);
        assertEquals(RagEvaluationService.BENCHMARK_QUERIES.size(), report.totalQueries());
        assertEquals("NO_DATA", report.retrievalMode());
        assertEquals("SIMULATED", report.dataSource());
        assertEquals(0, report.totalDocuments());
        assertNotNull(report.warning());
        assertTrue(report.warning().contains("chưa có dữ liệu thực tế"));
    }

    @Test
    @DisplayName("Evaluate with lexical fallback from SQL when embedding fails and database has real chunks")
    void testLexicalFallbackWhenDatabaseHasRealChunks() {
        when(embeddingClient.embed(anyString())).thenThrow(new RuntimeException("Gemini API offline"));

        JdbcTemplate mockJdbc = mock(JdbcTemplate.class);
        when(mockJdbc.queryForObject(anyString(), eq(Integer.class))).thenReturn(183);
        when(mockJdbc.query(anyString(), any(org.springframework.jdbc.core.RowMapper.class), any(), any(), any(), any()))
                .thenAnswer(inv -> List.of(
                        new SimilarChunk(101L, 1L, "01-trao-nguoc-da-day-thuc-quan.pdf",
                                "Tài liệu về trào ngược dạ dày thực quản GERD", 0.15, null)
                ));

        RagEvaluationService serviceWithDb = new RagEvaluationService(embeddingClient, embeddingStore, mockJdbc);
        RagEvaluationReport report = serviceWithDb.evaluate(5);

        assertNotNull(report);
        assertEquals("LEXICAL_FALLBACK", report.retrievalMode());
        assertEquals("DATABASE", report.dataSource());
        assertEquals(183, report.totalDocuments());
        assertNull(report.warning());
        assertTrue(report.hitRateAt1() > 0.0);
    }

    @Test
    @DisplayName("Evaluate keeps VECTOR mode with warning when only part of queries fall back to SQL")
    void testPartialSqlFallbackKeepsVectorModeWithWarning() {
        float[] vector = new float[]{0.1f, 0.2f};
        when(embeddingClient.embed(anyString()))
                .thenReturn(vector)
                .thenThrow(new RuntimeException("429 RESOURCE_EXHAUSTED"));
        when(embeddingStore.findTopK(any(), anyInt())).thenReturn(List.of(
                new SimilarChunk(101L, 1L, "01-trao-nguoc-da-day-thuc-quan.pdf",
                        "Tài liệu về trào ngược dạ dày thực quản GERD", 0.12, null)
        ));

        JdbcTemplate mockJdbc = mock(JdbcTemplate.class);
        when(mockJdbc.queryForObject(anyString(), eq(Integer.class))).thenReturn(183);
        when(mockJdbc.query(anyString(), any(org.springframework.jdbc.core.RowMapper.class), any(), any(), any(), any()))
                .thenReturn(List.of(
                        new SimilarChunk(202L, 2L, "02-viem-loet-da-day-ta-trang-hp.pdf",
                                "Tài liệu về viêm loét dạ dày tá tràng và HP", 0.15, null)
                ));

        RagEvaluationService serviceWithDb = new RagEvaluationService(embeddingClient, embeddingStore, mockJdbc);
        RagEvaluationReport report = serviceWithDb.evaluate(5);

        assertEquals("VECTOR", report.retrievalMode());
        assertEquals("DATABASE", report.dataSource());
        assertEquals(183, report.totalDocuments());
        assertNotNull(report.warning());
    }

    @Test
    @DisplayName("Cached report is returned on getLatestReport")
    void testGetLatestReport() {
        RagEvaluationReport report1 = evaluationService.getLatestReport();
        assertNotNull(report1);
        RagEvaluationReport report2 = evaluationService.getLatestReport();
        assertSame(report1, report2);
    }

    @Test
    @DisplayName("Reject out-of-range topK values")
    void testOutOfRangeTopKThrows() {
        assertThrows(IllegalArgumentException.class, () -> evaluationService.evaluate(0));
        assertThrows(IllegalArgumentException.class, () -> evaluationService.evaluate(-3));
        assertThrows(IllegalArgumentException.class, () -> evaluationService.evaluate(51));
    }

    @Test
    @DisplayName("Verify Spring container can instantiate RagEvaluationService unambiguously with @Autowired")
    void verifySpringInstantiation() {
        GenericApplicationContext context = new GenericApplicationContext();
        context.registerBean("embeddingClient", GeminiEmbeddingClient.class, () -> embeddingClient);
        context.registerBean("embeddingStore", EmbeddingStore.class, () -> embeddingStore);
        context.registerBean("postgresDataSource", DataSource.class, () -> dataSource);
        context.registerBean(RagEvaluationService.class);
        context.refresh();

        RagEvaluationService bean = context.getBean(RagEvaluationService.class);
        assertNotNull(bean);
        context.close();
    }
}
