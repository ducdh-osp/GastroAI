package vn.gastroai.be.application.document;

/** Kết quả đổi tên / URL nguồn của 1 tài liệu: giá trị TRƯỚC và SAU (đã chuẩn hoá) để ghi nhật ký. */
public record DocumentInfoChange(String oldTitle, String newTitle, String oldSourceUrl, String newSourceUrl) {
}
