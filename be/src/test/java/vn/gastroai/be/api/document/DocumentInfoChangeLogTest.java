package vn.gastroai.be.api.document;

import org.junit.jupiter.api.Test;
import vn.gastroai.be.application.document.DocumentInfoChange;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DocumentInfoChangeLogTest {

    @Test
    void longUrlKeepsHeadAndTail() {
        String url = "https://a.vn/tai-lieu/" + "x".repeat(400) + "/ban-cu.pdf";

        String text = DocumentUploadController.urlText(url);

        assertEquals(DocumentUploadController.MAX_URL_IN_LOG, text.length());
        assertTrue(text.startsWith("https://a.vn/tai-lieu/"), text);
        assertTrue(text.endsWith("/ban-cu.pdf"), text);
        assertTrue(text.contains("…"), text);
    }

    @Test
    void shortUrlIsUnchanged() {
        assertEquals("https://moh.gov.vn/gerd", DocumentUploadController.urlText("https://moh.gov.vn/gerd"));
        assertEquals("(trống)", DocumentUploadController.urlText(null));
    }

    @Test
    void worstCaseStillFitsInLogWithBothSides() {
        String longTitleOld = "A".repeat(255);
        String longTitleNew = "B".repeat(255);
        String oldUrl = "https://example.org/" + "a".repeat(1950) + "/cu.pdf";
        String newUrl = "https://example.org/" + "b".repeat(1950) + "/moi.pdf";

        String detail = DocumentUploadController.describeInfoChange(
                new DocumentInfoChange(longTitleOld, longTitleNew, oldUrl, newUrl));

        assertTrue(detail.length() < 1000, "Chi tiết phải dưới giới hạn 1.000 ký tự của nhật ký: " + detail.length());
        assertTrue(detail.contains("/cu.pdf → "), detail);
        assertTrue(detail.endsWith("/moi.pdf"), detail);
    }
}
