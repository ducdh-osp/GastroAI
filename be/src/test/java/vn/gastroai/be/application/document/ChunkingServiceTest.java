package vn.gastroai.be.application.document;

import org.junit.jupiter.api.Test;
import vn.gastroai.be.domain.rag.Chunk;
import vn.gastroai.be.domain.rag.Document;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChunkingServiceTest {

    private final ChunkingService chunkingService = new ChunkingService();

    private static Document documentWithText(String fullText) {
        Document document = new Document();
        document.setId(1L);
        document.setFullText(fullText);
        return document;
    }

    private List<Chunk> chunk(String text) {
        return chunkingService.chunk(documentWithText(text));
    }

    /** Thân mục ~ (sentences x 72) ký tự, mỗi câu nằm trên 1 dòng như PDF đã trích. */
    private static String body(String topic, int sentences) {
        StringBuilder text = new StringBuilder();
        for (int i = 1; i <= sentences; i++) {
            text.append("Cau ").append(i).append(" noi ve ").append(topic)
                    .append(" va cach theo doi trieu chung tai nha.\n");
        }
        return text.toString();
    }

    @Test
    void shortSectionsAreMergedInsteadOfStandingAloneAsTinyChunks() {
        List<Chunk> chunks = chunk("""
                2.2.2 Viem dai trang do amibe
                Xet nghiem: soi phan tim the ke hoac the tu duong.
                2.2.3 Viem dai trang mang gia
                Xet nghiem thuong qui: CTM, duong huyet, chuc nang gan.
                2.2.4 Viem tui thua dai trang
                Xet nghiem thuong qui: CTM, CRP.
                """);

        assertEquals(1, chunks.size());
        assertTrue(chunks.get(0).getContent().startsWith("2.2.2"));
        assertTrue(chunks.get(0).getContent().contains("2.2.4 Viem tui thua dai trang"));
    }

    @Test
    void startsANewChunkAtAHeadingOnceTheCurrentChunkIsLongEnough() {
        List<Chunk> chunks = chunk("2.2.2 Viem dai trang do amibe\n" + body("amibe", 9)
                + "2.2.3 Viem dai trang mang gia\n" + body("mang gia", 9));

        assertEquals(2, chunks.size());
        assertTrue(chunks.get(0).getContent().startsWith("2.2.2"));
        assertFalse(chunks.get(0).getContent().contains("mang gia"));
        assertTrue(chunks.get(1).getContent().startsWith("2.2.3"));
    }

    @Test
    void keepsShortUnrelatedParagraphsTogetherWhenNoHeadingPresent() {
        List<Chunk> chunks = chunk("""
                Doan mo dau ngan gon ve benh tieu hoa noi chung.

                Doan thu hai tiep tuc noi ve trieu chung thuong gap.
                """);

        assertEquals(1, chunks.size());
        assertTrue(chunks.get(0).getContent().contains("mo dau"));
        assertTrue(chunks.get(0).getContent().contains("trieu chung"));
    }

    @Test
    void doesNotMistakeDosesForSectionHeadings() {
        assertTrue(ChunkingService.isNumberedHeading("2.2.5 Dieu tri"));
        assertTrue(ChunkingService.isNumberedHeading("1.2. Lam sang"));
        assertFalse(ChunkingService.isNumberedHeading("2.5 mg moi ngay, chia 2 lan uong sau an."));
        assertFalse(ChunkingService.isNumberedHeading("0.5 ml/kg tiem bap."));
        assertFalse(ChunkingService.isNumberedHeading("10 mg moi ngay, chia 2 lan uong sau an."));

        List<Chunk> chunks = chunk("2.2.5 Dieu tri\n" + body("lieu dung", 9) + "2.5 mg moi ngay, chia 2 lan uong sau an.\n");

        assertEquals(1, chunks.size());
        assertTrue(chunks.get(0).getContent().endsWith("2.5 mg moi ngay, chia 2 lan uong sau an."));
    }

    @Test
    void splitsAtFontHeadingMarkerAndStripsItFromFinalContent() {
        List<Chunk> chunks = chunk("## BIEN CHUNG THUONG GAP\n" + body("bien chung", 9)
                + "## DIEU TRI\n" + body("dieu tri", 9));

        assertEquals(2, chunks.size());
        assertTrue(chunks.get(0).getContent().startsWith("BIEN CHUNG THUONG GAP"));
        assertTrue(chunks.get(1).getContent().startsWith("DIEU TRI"));
        chunks.forEach(chunk -> assertFalse(chunk.getContent().contains("##")));
    }

    @Test
    void preservesMarkdownH3AndPlainDoubleHashWithoutTrailingSpace() {
        List<Chunk> chunks = chunk("### Muc nho\n" + body("muc nho", 2) + "##khong-cach\n");

        assertEquals(1, chunks.size());
        String content = chunks.get(0).getContent();
        assertTrue(content.contains("### Muc nho"));
        assertTrue(content.contains("##khong-cach"));
    }

    @Test
    void dropsTableOfContentsLines() {
        List<Chunk> chunks = chunk("""
                MUC LUC
                1.1. Dinh nghia ............................................ 3
                1.2. Nguyen nhan . . . . . . . . . . . . . . . . . . . . . . 5
                1.3. Trieu chung ………………………………………… 7
                1.1. Dinh nghia
                Viem gan B la tinh trang gan bi viem do virus HBV gay ra.
                """);

        assertEquals(1, chunks.size());
        String content = chunks.get(0).getContent();
        assertFalse(content.contains("...."));
        assertFalse(content.contains("Nguyen nhan"));
        assertFalse(content.contains("Trieu chung"));
        assertTrue(content.contains("Viem gan B la tinh trang gan bi viem"));
    }

    @Test
    void longSectionIsCutAtSentenceEndsAndEveryPartRepeatsTheSectionHeading() {
        // Câu dài, mỗi câu bị ngắt thành 2 dòng như PDF - nhiều dòng không kết thúc bằng dấu chấm.
        StringBuilder text = new StringBuilder("3.1 Dieu tri noi khoa\n");
        for (int i = 1; i <= 60; i++) {
            text.append("Buoc ").append(i).append(" trong phac do dieu tri noi khoa can duoc bac si\n")
                    .append("theo doi va dieu chinh lieu theo dap ung cua nguoi benh.\n");
        }

        List<Chunk> chunks = chunk(text.toString());

        assertTrue(chunks.size() >= 3);
        for (int i = 0; i < chunks.size(); i++) {
            String content = chunks.get(i).getContent();
            assertTrue(content.length() <= ChunkingService.MAX_CHUNK_SIZE, "Chunk vuot qua 2000 ky tu: " + content.length());
            assertTrue(content.startsWith("3.1 Dieu tri noi khoa"), "Chunk " + i + " thieu ten muc");
            assertTrue(content.endsWith("nguoi benh."), "Chunk " + i + " bi cat giua cau");
        }
        String all = String.join("\n", chunks.stream().map(Chunk::getContent).toList());
        assertTrue(all.contains("Buoc 60 trong phac do"));
    }

    @Test
    void veryLongParagraphIsSplitBySentenceNeverMidWord() {
        // DOCX: cả đoạn văn dài nằm trên 1 dòng.
        String paragraph = "Nguoi benh viem gan B man can xet nghiem dinh ky de theo doi chuc nang gan. ".repeat(80).strip();

        List<Chunk> chunks = chunk(paragraph);

        assertTrue(chunks.size() >= 3);
        for (Chunk chunk : chunks) {
            assertTrue(chunk.getContent().length() <= ChunkingService.MAX_CHUNK_SIZE);
            assertTrue(chunk.getContent().startsWith("Nguoi benh"), "Bat dau giua cau: " + chunk.getContent().substring(0, 20));
            assertTrue(chunk.getContent().endsWith("chuc nang gan."));
        }
    }

    @Test
    void neverProducesAChunkLongerThanMaxChunkSizeEvenWithoutSpaces() {
        List<Chunk> chunks = chunk("A".repeat(1899) + "\n\n" + "B".repeat(1989));

        int total = 0;
        for (Chunk chunk : chunks) {
            assertTrue(chunk.getContent().length() <= ChunkingService.MAX_CHUNK_SIZE,
                    "Chunk vuot qua 2000 ky tu: " + chunk.getContent().length());
            total += chunk.getContent().replaceAll("[^AB]", "").length();
        }
        assertTrue(total >= 1899 + 1989, "Mat noi dung khi chia");
    }

    @Test
    void shortTailIsAppendedToThePreviousChunkInsteadOfStandingAlone() {
        List<Chunk> chunks = chunk("## TONG QUAN\n" + body("tong quan", 24) + "## LIEN HE\nGoi 115 khi cap cuu.\n");

        String last = chunks.get(chunks.size() - 1).getContent();
        assertTrue(last.endsWith("Goi 115 khi cap cuu."));
        assertTrue(last.length() >= ChunkingService.MIN_CHUNK_SIZE);
    }
}
