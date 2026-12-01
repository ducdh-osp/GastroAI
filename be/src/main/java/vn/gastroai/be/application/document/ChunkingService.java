package vn.gastroai.be.application.document;

import org.springframework.stereotype.Service;
import vn.gastroai.be.domain.rag.Chunk;
import vn.gastroai.be.domain.rag.Document;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Chia nội dung tài liệu thành các đoạn để tạo vector (UC0033).
 * <p>
 * Bộ trích chữ PDF/DOCX trả về mỗi dòng (PDF) hoặc mỗi đoạn văn (DOCX) trên 1 dòng, không có
 * dòng trống giữa các đoạn, nên ở đây làm việc theo từng DÒNG:
 * <ul>
 *   <li>Tiêu đề mục (dòng có dấu "## " của bộ trích chữ, hoặc dạng "2.1 ...") là chỗ nên cắt,
 *   nhưng chỉ cắt khi đoạn đang gom đã đủ dài; mục ngắn được gộp tiếp với mục sau, tránh các
 *   đoạn vài chục chữ vừa thiếu ngữ cảnh vừa tốn 1 lượt gọi Gemini.</li>
 *   <li>Đoạn đầy thì cắt ở cuối câu gần nhất (lùi tối đa MAX_CARRY_SIZE ký tự), không cắt giữa
 *   từ; nếu buộc phải cắt giữa câu thì đoạn sau lặp lại khoảng OVERLAP_SIZE ký tự cuối đoạn trước.</li>
 *   <li>Đoạn tiếp theo của cùng một mục được lặp lại tên mục ở đầu, để vẫn biết đoạn đó nói về gì.</li>
 *   <li>Dòng mục lục ("4.1. Kết luận ........ 87") bị bỏ: chỉ có số trang, không có nội dung.</li>
 * </ul>
 */
@Service
public class ChunkingService {

    static final int MAX_CHUNK_SIZE = 2000;
    /** Mục ngắn hơn chừng này (ký tự) được gộp tiếp với mục sau thay vì đứng riêng 1 đoạn. */
    static final int MIN_CHUNK_SIZE = 500;
    private static final int OVERLAP_SIZE = 200;
    /** Dòng dài hơn (thường là 1 đoạn văn trong DOCX) được tách trước theo câu. */
    private static final int MAX_LINE_SIZE = 1200;
    /** Khi đoạn đầy, lùi tối đa chừng này ký tự để tìm chỗ hết câu mà cắt. */
    private static final int MAX_CARRY_SIZE = 600;
    /** Tên mục dài hơn thì không lặp lại ở đầu các đoạn tiếp theo. */
    private static final int MAX_HEADING_PREFIX = 150;

    static final String FONT_HEADING_MARKER = "## ";

    /** Tiêu đề đánh số nhiều cấp: "2.1 ...", "2.1. ...", "2.1.3 ...". Không nhận "1. ..." (danh sách). */
    private static final Pattern SECTION_HEADING = Pattern.compile("^\\d+\\.\\d+(\\.\\d+)*\\.?\\s+\\S.*");

    /** "2.5 mg mỗi ngày" là liều dùng, không phải tiêu đề mục 2.5. */
    private static final Pattern NUMBER_WITH_UNIT = Pattern.compile(
            "^\\d+\\.\\d+\\s*(mg|g|kg|mcg|µg|ug|ml|l|dl|mmol|µmol|umol|iu|ui|cm|mm|%)(\\s|$|[,.;:)/]).*",
            Pattern.CASE_INSENSITIVE);

    /** Dòng mục lục: chữ + dấu chấm dẫn ("....", ". . . .", "……") + số trang ở cuối. */
    private static final Pattern TOC_LINE = Pattern.compile(
            "^.*?(?:(?:\\.\\s?){4,}|(?:…\\s?){2,})\\s*(?:\\d{1,4}|[ivxlcIVXLC]{1,6})$");

    /** Không tính dấu ":" - dòng kết thúc bằng ":" thường mở đầu một danh sách, cắt ở đó là tách rời danh sách. */
    private static final Pattern SENTENCE_END = Pattern.compile(".*[.!?;…][)\"”’\\]]*$");

    public List<Chunk> chunk(Document document) {

        String fullText = document.getFullText();

        if (fullText == null || fullText.isBlank()) {
            throw new IllegalArgumentException(
                    "Document không có fullText để chunk");
        }

        ChunkBuilder builder = new ChunkBuilder();
        for (Line line : parseLines(normalize(fullText))) {
            if (line.heading()) {
                builder.heading(line.text());
            } else {
                builder.body(line.text());
            }
        }
        List<String> chunkContents = builder.finish();

        List<Chunk> chunks = new ArrayList<>();

        for (int i = 0; i < chunkContents.size(); i++) {
            Chunk chunk = new Chunk();

            chunk.setDocument(document);
            chunk.setChunkIndex(i);
            chunk.setContent(chunkContents.get(i));

            chunks.add(chunk);
        }

        return chunks;
    }

    private String normalize(String text) {
        return text
                .replace("\r\n", "\n")
                .replace("\r", "\n")
                .replaceAll("[ \\t]+", " ")
                .trim();
    }

    private List<Line> parseLines(String text) {
        List<Line> lines = new ArrayList<>();

        for (String raw : text.split("\n")) {
            String line = raw.strip();

            boolean fontHeading = line.startsWith(FONT_HEADING_MARKER.strip());
            if (fontHeading) {
                line = line.substring(FONT_HEADING_MARKER.strip().length()).strip();
            }

            if (line.isEmpty() || TOC_LINE.matcher(line).matches()) {
                continue;
            }

            lines.add(new Line(line, fontHeading || isNumberedHeading(line)));
        }

        return lines;
    }

    static boolean isNumberedHeading(String line) {
        return SECTION_HEADING.matcher(line).matches() && !NUMBER_WITH_UNIT.matcher(line).matches();
    }

    private static boolean endsSentence(String line) {
        return SENTENCE_END.matcher(line).matches();
    }

    /** Tách dòng quá dài theo câu (không được thì theo dấu cách) thành các mẩu ≤ MAX_LINE_SIZE. */
    private static List<String> splitLongLine(String line) {
        List<String> pieces = new ArrayList<>();
        String rest = line;

        while (rest.length() > MAX_LINE_SIZE) {
            int cut = findCutPoint(rest, MAX_LINE_SIZE);
            pieces.add(rest.substring(0, cut).strip());
            rest = rest.substring(cut).strip();
        }
        if (!rest.isEmpty()) {
            pieces.add(rest);
        }

        return pieces;
    }

    private static int findCutPoint(String text, int maxLength) {

        int minCut = maxLength / 2;

        for (int i = maxLength; i > minCut; i--) {
            char previous = text.charAt(i - 1);
            if ((previous == '.' || previous == '!' || previous == '?' || previous == ';')
                    && Character.isWhitespace(text.charAt(i))) {
                return i;
            }
        }

        int lastSpace = text.lastIndexOf(' ', maxLength);
        if (lastSpace > minCut) {
            return lastSpace;
        }

        return maxLength;
    }

    /** Khoảng OVERLAP_SIZE ký tự cuối, bắt đầu ở đầu một từ. */
    private static String getOverlap(String text) {

        if (text.length() <= OVERLAP_SIZE) {
            return text;
        }

        int start = text.length() - OVERLAP_SIZE;
        int nextSpace = text.indexOf(' ', start);

        if (nextSpace > 0 && nextSpace < text.length() - 1) {
            return text.substring(nextSpace + 1);
        }

        return text.substring(start);
    }

    private record Line(String text, boolean heading) {
    }

    /**
     * Gom các dòng thành đoạn. "lines" là các dòng của đoạn đang gom; các dòng từ vị trí
     * freshStart trở đi là nội dung chưa có trong đoạn nào (phía trước là tên mục / phần lặp lại).
     */
    private static final class ChunkBuilder {

        private final List<String> chunks = new ArrayList<>();
        private final List<String> lines = new ArrayList<>();
        private int freshStart = 0;
        private int length = 0;
        private String sectionHeading;

        void heading(String text) {
            if (freshLength() >= MIN_CHUNK_SIZE) {
                emitAll();
            }
            sectionHeading = text.length() <= MAX_HEADING_PREFIX ? text : null;
            body(text);
        }

        void body(String text) {
            for (String piece : splitLongLine(text)) {
                add(piece);
            }
        }

        List<String> finish() {
            if (freshStart < lines.size()) {
                String fresh = String.join("\n", lines.subList(freshStart, lines.size()));
                int last = chunks.size() - 1;

                // Phần cuối quá ngắn thì nối vào đoạn trước (bỏ tên mục / phần lặp lại), không để đứng riêng.
                if (last >= 0 && fresh.length() < MIN_CHUNK_SIZE
                        && chunks.get(last).length() + 1 + fresh.length() <= MAX_CHUNK_SIZE) {
                    chunks.set(last, chunks.get(last) + "\n" + fresh);
                } else {
                    chunks.add(String.join("\n", lines));
                }
            }
            reset();
            return chunks;
        }

        private void add(String piece) {
            if (!lines.isEmpty() && length + 1 + piece.length() > MAX_CHUNK_SIZE && freshStart < lines.size()) {
                cutAndContinue();
            }
            append(piece);
        }

        /** Đoạn đã đầy: cắt ở cuối câu gần nhất, phần sau chuyển sang đoạn mới (có tên mục ở đầu). */
        private void cutAndContinue() {
            int count = lines.size();
            int cut = count;

            if (!endsSentence(lines.get(count - 1))) {
                int carryLength = 0;
                // k > freshStart: đoạn được cắt ra phải còn ít nhất 1 dòng nội dung mới.
                for (int k = count - 1; k > freshStart; k--) {
                    carryLength += lines.get(k).length() + 1;
                    if (carryLength > MAX_CARRY_SIZE) {
                        break;
                    }
                    if (endsSentence(lines.get(k - 1))) {
                        cut = k;
                        break;
                    }
                }
            }

            String chunk = String.join("\n", lines.subList(0, cut));
            List<String> carry = new ArrayList<>(lines.subList(cut, count));
            boolean cutMidSentence = !endsSentence(lines.get(cut - 1));
            chunks.add(chunk);
            reset();

            if (sectionHeading != null && (carry.isEmpty() || !carry.get(0).equals(sectionHeading))) {
                append(sectionHeading);
            }
            if (carry.isEmpty() && cutMidSentence) {
                append(getOverlap(chunk));
            }
            freshStart = lines.size();
            carry.forEach(this::append);
        }

        private void emitAll() {
            if (freshStart < lines.size()) {
                chunks.add(String.join("\n", lines));
            }
            reset();
        }

        private int freshLength() {
            int fresh = 0;
            for (int i = freshStart; i < lines.size(); i++) {
                fresh += lines.get(i).length() + 1;
            }
            return fresh;
        }

        private void append(String line) {
            length += lines.isEmpty() ? line.length() : line.length() + 1;
            lines.add(line);
        }

        private void reset() {
            lines.clear();
            length = 0;
            freshStart = 0;
        }
    }
}
