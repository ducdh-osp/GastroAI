package vn.gastroai.be.api.cms.rbac;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import vn.gastroai.be.domain.admin.CmsRole;

/** SCR-AD-14 - tao tai khoan nhan su CMS moi, chi Admin goi duoc. */
public record CreateCmsAccountRequest(
        @NotBlank @Size(max = 255, message = "Họ và tên tối đa 255 ký tự") String fullName,
        @NotBlank @Email String email,
        @NotNull CmsRole role,
        @NotBlank String password
) {
}
