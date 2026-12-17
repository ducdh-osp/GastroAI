package vn.gastroai.be.api.document;

/**
 * Body của PATCH /documents/{id}. Theo ngữ nghĩa PATCH, trường KHÔNG gửi lên thì giữ nguyên:
 * <ul>
 *   <li>không có "title" -> giữ tên cũ;</li>
 *   <li>không có "sourceUrl" -> giữ URL cũ; gửi "sourceUrl": null hoặc "" -> xoá URL.</li>
 * </ul>
 * Dùng class có setter thay cho record để phân biệt "không gửi" với "gửi null": Jackson chỉ gọi
 * setter khi trường có mặt trong JSON (kể cả giá trị null).
 */
public class UpdateDocumentInfoRequest {
    private String title;
    private String sourceUrl;
    private boolean sourceUrlProvided;

    public UpdateDocumentInfoRequest() {
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getSourceUrl() {
        return sourceUrl;
    }

    public void setSourceUrl(String sourceUrl) {
        this.sourceUrl = sourceUrl;
        this.sourceUrlProvided = true;
    }

    public boolean sourceUrlProvided() {
        return sourceUrlProvided;
    }
}
