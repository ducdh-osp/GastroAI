package vn.gastroai.be.application.document;

import java.util.Objects;

/** Kết quả đổi tên / URL nguồn của 1 tài liệu: giá trị TRƯỚC và SAU (đã chuẩn hoá) để ghi nhật ký. */
public record DocumentInfoChange(String oldTitle, String newTitle, String oldSourceUrl, String newSourceUrl) {

    /** true khi tên hoặc URL thực sự khác giá trị cũ. */
    public boolean changed() {
        return !Objects.equals(oldTitle, newTitle) || !Objects.equals(oldSourceUrl, newSourceUrl);
    }
}
