package vn.gastroai.be.application.triage;

import org.springframework.stereotype.Service;
import vn.gastroai.be.infrastructure.ai.GeminiNegationConfirmationClient;
import vn.gastroai.be.domain.triage.CareRecommendation;
import vn.gastroai.be.domain.triage.TriageResult;
import vn.gastroai.be.domain.triage.StructuredTriageResult;
import vn.gastroai.be.domain.triage.SymptomAssessmentInput;
import vn.gastroai.be.domain.triage.SymptomAssessmentInput.ActivityImpact;
import vn.gastroai.be.domain.triage.SymptomAssessmentInput.Duration;
import vn.gastroai.be.domain.triage.SymptomAssessmentInput.PatientGroup;
import vn.gastroai.be.domain.triage.SymptomAssessmentInput.Progression;
import vn.gastroai.be.domain.triage.SymptomAssessmentInput.SeverityLevel;
import vn.gastroai.be.domain.triage.SymptomAssessmentInput.WarningSign;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * UC0034 - sàng lọc an toàn tầng 1: đối sánh từ khóa dấu hiệu cấp cứu trên câu hỏi/tin nhắn
 * của người dùng, ưu tiên recall cao (thà báo nhầm còn hơn bỏ sót ca thật) nên dùng substring
 * match đơn giản, không dùng NLP/ML - dễ audit, dễ giải thích khi bảo vệ.
 *
 * Khi lớp từ khóa cục bộ đã khớp KHẨN CẤP, có thêm 1 lớp xác nhận ngữ nghĩa qua Gemini
 * (GeminiNegationConfirmationClient) để bắt các câu phủ định nằm NGOÀI phạm vi 4 từ liền
 * trước mà matchesWithoutNegation() không bắt được - xem Javadoc của client đó. Lớp này luôn
 * fail-open nên không đổi hành vi hiện có khi Gemini chậm/lỗi/tắt, chỉ có thể LOẠI bớt báo
 * động giả, không bao giờ làm mất báo động thật.
 */
@Service
public class TriageService {
    private final TriageKeywordSource keywordSource;
    private final GeminiNegationConfirmationClient negationConfirmationClient;

    private static final Map<WarningSign, String> WARNING_GROUPS = Map.ofEntries(
            Map.entry(WarningSign.BLOOD_IN_VOMIT, "XUAT_HUYET_TIEU_HOA"),
            Map.entry(WarningSign.BLACK_OR_BLOODY_STOOL, "XUAT_HUYET_TIEU_HOA"),
            Map.entry(WarningSign.SUDDEN_SEVERE_ABDOMINAL_PAIN, "DAU_BUNG_CAP_TINH"),
            Map.entry(WarningSign.RIGID_OR_TENDER_ABDOMEN, "DAU_BUNG_CAP_TINH"),
            Map.entry(WarningSign.UNABLE_TO_PASS_STOOL_OR_GAS, "TAC_RUOT"),
            Map.entry(WarningSign.UNABLE_TO_URINATE, "KHONG_THE_DI_TIEU"),
            Map.entry(WarningSign.BREATHING_DIFFICULTY_OR_CHEST_PAIN, "KEM_HO_HAP_TIM_MACH"),
            Map.entry(WarningSign.FAINTING_OR_CONFUSION, "SOC_MAT_MAU"),
            Map.entry(WarningSign.HIGH_FEVER_WITH_ABDOMINAL_PAIN, "NHIEM_TRUNG_NANG"),
            Map.entry(WarningSign.PAIN_RADIATING_TO_BACK_OR_SHOULDER, "DAU_LAN_CO_QUAN_KHAC"),
            Map.entry(WarningSign.DIABETES_WITH_VOMITING, "TIEU_DUONG_KEM_NON"),
            Map.entry(WarningSign.JAUNDICE_WITH_ABDOMINAL_PAIN, "VANG_DA_KEM_DAU_BUNG"),
            Map.entry(WarningSign.SEVERE_DEHYDRATION, "MAT_NUOC_NANG"),
            Map.entry(WarningSign.UNEXPLAINED_WEIGHT_LOSS, "SUT_CAN_KHONG_RO_NGUYEN_NHAN"),
            Map.entry(WarningSign.DIFFICULT_OR_PAINFUL_SWALLOWING, "KHO_NUOT_DAU_KHI_NUOT"));

    private static final Set<WarningSign> EMERGENCY_SIGNS = Set.of(
            WarningSign.BLOOD_IN_VOMIT,
            WarningSign.BLACK_OR_BLOODY_STOOL,
            WarningSign.SUDDEN_SEVERE_ABDOMINAL_PAIN,
            WarningSign.RIGID_OR_TENDER_ABDOMEN,
            WarningSign.UNABLE_TO_PASS_STOOL_OR_GAS,
            WarningSign.UNABLE_TO_URINATE,
            WarningSign.BREATHING_DIFFICULTY_OR_CHEST_PAIN,
            WarningSign.FAINTING_OR_CONFUSION,
            WarningSign.HIGH_FEVER_WITH_ABDOMINAL_PAIN,
            WarningSign.PAIN_RADIATING_TO_BACK_OR_SHOULDER,
            WarningSign.DIABETES_WITH_VOMITING,
            WarningSign.JAUNDICE_WITH_ABDOMINAL_PAIN,
            WarningSign.SEVERE_DEHYDRATION);

    /**
     * Mã nhóm từ khóa (vd "XUAT_HUYET_TIEU_HOA") tương ứng các WarningSign trong
     * EMERGENCY_SIGNS - suy ra từ WARNING_GROUPS để check() (chat tự do, chỉ có mã nhóm string,
     * không có WarningSign) và assess() (form có cấu trúc) luôn dùng CHUNG 1 định nghĩa "khẩn
     * cấp thật". Trước đây check() coi MỌI nhóm khớp là khẩn cấp ngang nhau (kể cả nhóm ALARM
     * như sụt cân/khó nuốt, vốn ở assess() chỉ lên MODERATE) - suy ra tự động từ đây để nếu
     * EMERGENCY_SIGNS đổi thì check() tự đổi theo, không bị lệch lại lần nữa.
     */
    private static final Set<String> EMERGENCY_GROUP_CODES = WARNING_GROUPS.entrySet().stream()
            .filter(entry -> EMERGENCY_SIGNS.contains(entry.getKey()))
            .map(Map.Entry::getValue)
            .collect(Collectors.toUnmodifiableSet());

    public TriageService(TriageKeywordSource keywordSource,
            GeminiNegationConfirmationClient negationConfirmationClient) {
        this.keywordSource = keywordSource;
        this.negationConfirmationClient = negationConfirmationClient;
    }

    /**
     * matchedGroups khác rỗng không còn đồng nghĩa với emergency=true: nhóm ALARM (sụt cân,
     * khó nuốt...) vẫn được trả về trong matchedGroups để FE nhắc bệnh nhân nên đi khám, nhưng
     * chỉ nhóm nằm trong EMERGENCY_GROUP_CODES mới set emergency=true (gọi 115/bắn alert CMS).
     *
     * Khi đã khớp KHẨN CẤP, gọi thêm GeminiNegationConfirmationClient để xác nhận lại - chỉ
     * trường hợp hiếm này mới chạm Gemini, các tin nhắn không khớp từ khóa nào vẫn tức thời và
     * độc lập với Gemini như thiết kế ban đầu. Client đó fail-open (xem Javadoc) nên khi không
     * xác nhận được là phủ định, nhóm KHẨN CẤP vẫn được giữ nguyên trong matchedGroups.
     */
    public TriageResult check(String message) {
        String normalized = normalize(message);
        List<String> matchedGroups = new ArrayList<>();

        for (Map.Entry<String, List<String>> group : keywordSource.keywordsByGroup().entrySet()) {
            boolean matched = group.getValue().stream().anyMatch(keyword -> matchesWithoutNegation(normalized, keyword));
            if (matched) {
                matchedGroups.add(group.getKey());
            }
        }

        if (matchedGroups.isEmpty()) {
            return TriageResult.safe();
        }
        boolean emergency = matchedGroups.stream().anyMatch(EMERGENCY_GROUP_CODES::contains);
        if (emergency && negationConfirmationClient.isConfidentlyNegated(message)) {
            matchedGroups.removeAll(EMERGENCY_GROUP_CODES);
            emergency = matchedGroups.stream().anyMatch(EMERGENCY_GROUP_CODES::contains);
        }
        return new TriageResult(emergency, matchedGroups);
    }

    /**
     * UC0040: combines patient-reported severity, functional impact, progression, duration,
     * warning signs, and patient-group sensitivity thresholds. High-risk or uncertain patient
     * groups still receive a concrete severity classification from their detailed answers, with
     * earlier escalation and clinician review recommendations per §3.1/§3.3.
     */
    public StructuredTriageResult assess(SymptomAssessmentInput input) {
        Set<WarningSign> warningSigns = new LinkedHashSet<>();
        if (input.warningSigns() != null) {
            input.warningSigns().stream().filter(Objects::nonNull).forEach(warningSigns::add);
        }
        Set<String> matchedGroups = new LinkedHashSet<>();
        for (WarningSign sign : warningSigns) {
            String group = WARNING_GROUPS.get(sign);
            if (group != null) matchedGroups.add(group);
        }

        boolean emergency = warningSigns.stream().anyMatch(EMERGENCY_SIGNS::contains);
        List<String> reasons = new ArrayList<>();
        SeverityLevel severity;
        boolean needsClinicianReview = false;

        if (emergency) {
            severity = SeverityLevel.SEVERE;
            reasons.add("WARNING_SIGNS_PRESENT");
        } else {
            severity = input.reportedSeverity();
            reasons.add("SELF_REPORTED_SEVERITY");

            if (!warningSigns.isEmpty()) {
                needsClinicianReview = true;
                reasons.add("NON_EMERGENCY_WARNING_SIGNS_PRESENT");
                if (severity == SeverityLevel.MILD || severity == SeverityLevel.UNDETERMINED) {
                    severity = SeverityLevel.MODERATE;
                }
            }

            if (severity == SeverityLevel.MILD
                    && (input.activityImpact() != ActivityImpact.NONE
                    || input.progression() == Progression.WORSENING)) {
                severity = SeverityLevel.MODERATE;
                reasons.add("IMPACT_OR_WORSENING_ESCALATION");
            }

            boolean sensitiveGroup = input.patientGroup() == PatientGroup.UNDER_18
                    || input.patientGroup() == PatientGroup.PREGNANT_OR_RECENTLY_POSTPARTUM;
            if (sensitiveGroup
                    && severity == SeverityLevel.MODERATE
                    && (input.activityImpact() == ActivityImpact.PREVENTS_NORMAL_ACTIVITY
                    || input.progression() == Progression.WORSENING
                    || !warningSigns.isEmpty())) {
                severity = SeverityLevel.SEVERE;
                needsClinicianReview = true;
                reasons.add("SENSITIVE_GROUP_ESCALATION");
            }

            if (input.patientGroup() == PatientGroup.UNDER_18 && severity != SeverityLevel.MILD) {
                needsClinicianReview = true;
                reasons.add("PEDIATRIC_PRECAUTION");
            } else if (input.patientGroup() == PatientGroup.PREGNANT_OR_RECENTLY_POSTPARTUM) {
                needsClinicianReview = true;
                reasons.add("PREGNANT_OR_POSTPARTUM_PRECAUTION");
            } else if (input.patientGroup() == PatientGroup.UNSURE) {
                needsClinicianReview = true;
                reasons.add("PATIENT_GROUP_UNCERTAIN");
            }

            if (severity == SeverityLevel.SEVERE) {
                needsClinicianReview = true;
                if (input.reportedSeverity() == SeverityLevel.SEVERE) {
                    reasons.add("SEVERE_SELF_REPORTED_SYMPTOMS");
                }
            }

            if (severity == SeverityLevel.UNDETERMINED) {
                needsClinicianReview = true;
                reasons.add("NEEDS_MORE_INFORMATION");
            }

            if (input.duration() == SymptomAssessmentInput.Duration.UNSURE) {
                needsClinicianReview = true;
                reasons.add("DURATION_UNCLEAR");
            }
        }

        CareRecommendation careRecommendation = recommendCare(input, severity, emergency, needsClinicianReview);
        return new StructuredTriageResult(severity, emergency, List.copyOf(matchedGroups),
                List.copyOf(reasons), needsClinicianReview, careRecommendation);
    }

    private static CareRecommendation recommendCare(SymptomAssessmentInput input, SeverityLevel severity,
            boolean emergency, boolean requiresClinicianReview) {
        if (emergency) {
            return CareRecommendation.EMERGENCY_CARE;
        }
        if (requiresClinicianReview || severity == SeverityLevel.SEVERE) {
            return CareRecommendation.SEE_DOCTOR;
        }
        if (severity == SeverityLevel.MODERATE
                && (input.activityImpact() == ActivityImpact.PREVENTS_NORMAL_ACTIVITY
                || input.progression() == Progression.WORSENING)) {
            return CareRecommendation.SEE_DOCTOR;
        }
        if (isPersistentDuration(input.duration())) {
            return CareRecommendation.SEE_DOCTOR;
        }
        return CareRecommendation.SELF_CARE_AT_HOME;
    }

    private static boolean isPersistentDuration(Duration duration) {
        return duration == Duration.MORE_THAN_THREE_DAYS || duration == Duration.RECURRING;
    }

    /**
     * Chuẩn hóa về chữ thường, bỏ dấu tiếng Việt (vd "Đau Bụng Dữ Dội" -> "dau bung du doi")
     * để so khớp không phụ thuộc người dùng có gõ dấu hay không. "đ"/"Đ" không tách được dấu
     * qua NFD (là ký tự Unicode riêng, không phải "d" + dấu gạch) nên phải thay thủ công.
     */
    private static String normalize(String text) {
        String lower = text.toLowerCase(Locale.ROOT).replace('đ', 'd');
        return Normalizer.normalize(lower, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    private static final Set<String> NEGATION_WORDS = Set.of("khong", "chua", "het");
    private static final int NEGATION_LOOKBACK_WORDS = 4;

    /**
     * Tu noi mo dau menh de ly do ("vi" = "vì"/"bởi vì"). Phu dinh o menh de TRUOC tu nay khong
     * duoc tinh cho cum tu khoa o menh de SAU no - vd "khong ngu duoc VI dau bung du doi" la
     * trieu chung dang la LY DO (khang dinh), khong phai phu dinh trieu chung.
     */
    private static final String CLAUSE_CONNECTOR_WORD = "vi";

    /**
     * Dau cham cau ket thuc menh de. Phu dinh o menh de truoc dau nay khong duoc tinh cho menh
     * de sau - vd "khong chiu noi, dau bung du doi" la 2 menh de doc lap (phu dinh viec "chiu
     * noi", khong phai phu dinh trieu chung "dau bung du doi").
     */
    private static final Pattern CLAUSE_BOUNDARY = Pattern.compile("[,.;!?]");

    /**
     * Khop chuoi con nhu truoc day, nhung bo qua neu ngay truoc cum tu khoa (trong pham vi vai
     * tu) co tu phu dinh (khong/chua/het) - vd "khong bi dau bung du doi" se KHONG tinh la khop,
     * tranh bao nham khi benh nhan tu khai la KHONG co trieu chung. Van uu tien recall cao nhu
     * thiet ke ban dau: chi loai tru khi phu dinh nam rat gan tu khoa, con phu dinh o xa van
     * khong duoc phat hien (gioi han da biet, khong co NLP that su).
     */
    private static boolean matchesWithoutNegation(String normalized, String keyword) {
        int index = normalized.indexOf(keyword);
        while (index >= 0) {
            if (!isNegatedBefore(normalized, index)) {
                return true;
            }
            index = normalized.indexOf(keyword, index + 1);
        }
        return false;
    }

    /**
     * Quet nguoc tu gan cum tu khoa ra xa (toi da NEGATION_LOOKBACK_WORDS tu), dung lai ngay khi
     * gap ranh gioi menh de (dau cau hoac tu noi CLAUSE_CONNECTOR_WORD) vi phu dinh o menh de
     * khac khong anh huong cum tu khoa dang xet - xem lo hong thuc te da phat hien: truoc day
     * quet xuyen menh de nen "khong chiu noi, dau bung du doi" va "khong ngu duoc vi dau bung du
     * doi" bi coi nham la phu dinh trieu chung that.
     *
     * "chua het" ngay truoc trieu chung la mot ngoai le rieng: nghia la trieu chung VAN CON
     * (chua ket thuc), tuc KHANG DINH chu khong phu dinh - vd "van chua het dau bung du doi".
     * Rieng "het" dung mot minh (khong co "chua" ngay truoc) van la phu dinh binh thuong, vd "da
     * het dau bung du doi roi" dung nghia la trieu chung da cham dut.
     */
    private static boolean isNegatedBefore(String normalized, int matchIndex) {
        String[] precedingWords = normalized.substring(0, matchIndex).trim().split("\\s+");
        int start = Math.max(0, precedingWords.length - NEGATION_LOOKBACK_WORDS);
        int i = precedingWords.length - 1;
        while (i >= start) {
            String word = precedingWords[i];
            if (CLAUSE_BOUNDARY.matcher(word).find() || word.equals(CLAUSE_CONNECTOR_WORD)) {
                break;
            }
            if (word.equals("het") && i > 0 && precedingWords[i - 1].equals("chua")) {
                i -= 2;
                continue;
            }
            if (NEGATION_WORDS.contains(word)) {
                return true;
            }
            i--;
        }
        return false;
    }
}
