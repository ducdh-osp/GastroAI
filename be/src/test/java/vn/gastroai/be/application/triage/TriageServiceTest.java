package vn.gastroai.be.application.triage;

import org.junit.jupiter.api.Test;
import vn.gastroai.be.infrastructure.ai.GeminiNegationConfirmationClient;
import vn.gastroai.be.domain.triage.CareRecommendation;
import vn.gastroai.be.domain.triage.StructuredTriageResult;
import vn.gastroai.be.domain.triage.SymptomAssessmentInput;
import vn.gastroai.be.domain.triage.SymptomAssessmentInput.ActivityImpact;
import vn.gastroai.be.domain.triage.SymptomAssessmentInput.Duration;
import vn.gastroai.be.domain.triage.SymptomAssessmentInput.PatientGroup;
import vn.gastroai.be.domain.triage.SymptomAssessmentInput.PrimarySymptom;
import vn.gastroai.be.domain.triage.SymptomAssessmentInput.Progression;
import vn.gastroai.be.domain.triage.SymptomAssessmentInput.SeverityLevel;
import vn.gastroai.be.domain.triage.SymptomAssessmentInput.WarningSign;

import java.util.Set;
import vn.gastroai.be.domain.triage.TriageResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Test thuần logic (không @SpringBootTest, không cần GEMINI_API_KEY/DB) vì TriageService chỉ
 * so khớp string, không gọi API/DB nào - negationConfirmationClient dùng mock() nên mặc định
 * trả về false (không xác nhận được là phủ định), tức hành vi so khớp cục bộ y hệt trước khi
 * có lớp Gemini; test riêng bên dưới mới chỉnh khi cần giả lập Gemini xác nhận phủ định.
 */
class TriageServiceTest {

    private final GeminiNegationConfirmationClient negationConfirmationClient =
            mock(GeminiNegationConfirmationClient.class);
    private final TriageService triageService =
            new TriageService(new HardcodedTriageKeywordSource(), negationConfirmationClient);

    @Test
    void matchesEmergencyKeywordRegardlessOfDiacritics() {
        TriageResult result = triageService.check("Tôi bị đau bụng dữ dội quá, không đứng thẳng được");
        assertTrue(result.emergency());
        assertTrue(result.matchedGroups().contains("DAU_BUNG_CAP_TINH"));
    }

    @Test
    void matchesEvenWithoutVietnameseDiacritics() {
        TriageResult result = triageService.check("di ngoai ra mau tu sang gio");
        assertTrue(result.emergency());
        assertTrue(result.matchedGroups().contains("XUAT_HUYET_TIEU_HOA"));
    }

    @Test
    void matchesMultipleGroupsWhenBothPresent() {
        TriageResult result = triageService.check("Đau bụng dữ dội kèm khó thở, người nhà đang chóng mặt");
        assertTrue(result.emergency());
        assertTrue(result.matchedGroups().contains("DAU_BUNG_CAP_TINH"));
        assertTrue(result.matchedGroups().contains("KEM_HO_HAP_TIM_MACH"));
    }

    @Test
    void doesNotFlagOrdinaryQuestion() {
        TriageResult result = triageService.check("Ăn nhiều rau có tốt cho tiêu hóa không?");
        assertFalse(result.emergency());
        assertEquals(0, result.matchedGroups().size());
    }

    @Test
    void doesNotFlagWhenPatientExplicitlyDeniesTheSymptom() {
        TriageResult result = triageService.check("Tôi ăn bánh mì không bị đau bụng dữ dội");
        assertFalse(result.emergency());
        assertEquals(0, result.matchedGroups().size());
    }

    @Test
    void doesNotFlagNegationWithChuaOrHet() {
        assertEquals(0, triageService.check("Chưa bị đau bụng dữ dội, chỉ hơi khó chịu thôi").matchedGroups().size());
        assertEquals(0, triageService.check("Giờ đã hết đau bụng dữ dội rồi").matchedGroups().size());
    }

    /**
     * Lo hong phat hien thuc te: "khong/chua/het" quet xuyen menh de nen phu dinh mot VIEC KHAC
     * (khong phai trieu chung) van bi tinh nham la phu dinh trieu chung, bo sot ca khan cap that
     * - nguy hiem hon bao nham. Ca 4 cau duoi day truoc khi sua se bi tinh SAI la "khong canh
     * bao"; "Tôi không bị đau bụng dữ dội" la doi chung de dam bao fix khong lam mat kha nang
     * nhan phu dinh THAT.
     */
    @Test
    void stillFlagsEmergencyWhenNegationWordDeniesADifferentClause() {
        assertTrue(triageService.check("Tôi không chịu nổi, đau bụng dữ dội").emergency());
        assertTrue(triageService.check("Tôi không ngủ được vì đau bụng dữ dội").emergency());
        assertTrue(triageService.check("Uống thuốc không đỡ, đau bụng dữ dội").emergency());
        assertTrue(triageService.check("Từ tối qua vẫn chưa hết đau bụng dữ dội").emergency());
    }

    @Test
    void stillSuppressesRealNegationRightBeforeTheKeyword() {
        assertFalse(triageService.check("Tôi không bị đau bụng dữ dội").emergency());
    }

    @Test
    void stillFlagsEmergencyWhenNegationWordIsFarFromTheKeywordAndGeminiDoesNotConfirm() {
        // Lop so khop cuc bo (matchesWithoutNegation) van KHONG bat duoc phu dinh o xa cum tu
        // khoa - day la gioi han co chu dich de giu recall cao cua rieng lop do. Lop xac nhan
        // Gemini (mock o day, luon tra ve false mac dinh) moi la noi co the bat them truong hop
        // nay trong thuc te; test duoi dung mock tra ve true de kiem chung dung wiring do.
        TriageResult result = triageService.check(
                "Tôi không có triệu chứng gì bất thường ngoài việc đột nhiên bị đau bụng dữ dội");
        assertTrue(result.emergency());
    }

    @Test
    void suppressesEmergencyWhenGeminiConfidentlyConfirmsNegation() {
        when(negationConfirmationClient.isConfidentlyNegated(anyString())).thenReturn(true);

        TriageResult result = triageService.check(
                "Tôi không có triệu chứng gì bất thường ngoài việc đột nhiên bị đau bụng dữ dội");

        assertFalse(result.emergency());
        assertFalse(result.matchedGroups().contains("DAU_BUNG_CAP_TINH"));
    }

    @Test
    void doesNotCallGeminiWhenNoKeywordMatchedAtAll() {
        triageService.check("Ăn nhiều rau có tốt cho tiêu hóa không?");

        verify(negationConfirmationClient, never()).isConfidentlyNegated(anyString());
    }

    @Test
    void doesNotCallGeminiWhenOnlyAlarmFeatureGroupMatchedNoEmergency() {
        triageService.check("Gần đây tôi tự nhiên sụt cân không rõ nguyên nhân");

        verify(negationConfirmationClient, never()).isConfidentlyNegated(anyString());
    }

    @Test
    void geminiConfirmationKeepsAlarmFeatureGroupWhenOnlyEmergencyPartIsNegated() {
        when(negationConfirmationClient.isConfidentlyNegated(anyString())).thenReturn(true);

        // "khong" o cach xa cum "dau bung du doi" (ngoai pham vi 4 tu) nen lop cuc bo KHONG tu
        // loai duoc no - emergency=true sau pha cuc bo, chi lop Gemini (mock tra ve true) moi
        // loai duoc trong test nay. Nhom ALARM "kho nuot" o dau cau khong bi phu dinh nao anh
        // huong nen phai con nguyen sau khi loai rieng nhom KHAN CAP.
        TriageResult result = triageService.check(
                "Tôi khó nuốt vài ngày nay. Tôi không có triệu chứng gì bất thường ngoài việc"
                        + " đột nhiên bị đau bụng dữ dội");

        assertFalse(result.emergency());
        assertTrue(result.matchedGroups().contains("KHO_NUOT_DAU_KHI_NUOT"));
        assertFalse(result.matchedGroups().contains("DAU_BUNG_CAP_TINH"));
    }

    @Test
    void alarmFeatureGroupMatchesButDoesNotFlagEmergency() {
        TriageResult result = triageService.check("Gần đây tôi tự nhiên sụt cân không rõ nguyên nhân");
        assertFalse(result.emergency());
        assertTrue(result.matchedGroups().contains("SUT_CAN_KHONG_RO_NGUYEN_NHAN"));
    }

    @Test
    void difficultSwallowingAlarmGroupDoesNotFlagEmergencyEither() {
        TriageResult result = triageService.check("Tôi bị khó nuốt mấy ngày nay");
        assertFalse(result.emergency());
        assertTrue(result.matchedGroups().contains("KHO_NUOT_DAU_KHI_NUOT"));
    }

    @Test
    void newlyElevatedAbdominalWarningGroupsAreEmergencyInFreeTextToo() {
        for (String message : Set.of("Tôi sốt cao kèm đau bụng",
                "Đau bụng lan ra sau lưng", "Vàng da kèm đau bụng")) {
            TriageResult result = triageService.check(message);

            assertTrue(result.emergency(), message);
            assertFalse(result.matchedGroups().isEmpty(), message);
        }
    }

    @Test
    void emergencyGroupStillWinsWhenMixedWithAlarmFeatureGroup() {
        TriageResult result = triageService.check(
                "Tôi khó nuốt vài ngày nay và hôm nay thì đau bụng dữ dội dột ngột");
        assertTrue(result.emergency());
        assertTrue(result.matchedGroups().contains("KHO_NUOT_DAU_KHI_NUOT"));
        assertTrue(result.matchedGroups().contains("DAU_BUNG_CAP_TINH"));
    }

    @Test
    void emergencyWarningOverridesEveryPatientGroupAndReportedSeverity() {
        for (PatientGroup group : PatientGroup.values()) {
            SymptomAssessmentInput input = input(SeverityLevel.MILD, ActivityImpact.NONE,
                    Progression.STABLE, Duration.ONE_TO_THREE_DAYS, group,
                    Set.of(WarningSign.BLOOD_IN_VOMIT));

            StructuredTriageResult result = triageService.assess(input);

            assertTrue(result.emergency());
            assertEquals(SeverityLevel.SEVERE, result.severityLevel());
            assertTrue(result.reasonCodes().contains("WARNING_SIGNS_PRESENT"));
        }
    }

    @Test
    void under18ModerateWithImpactAndWorseningEscalatesToSevereAndRecommendsDoctor() {
        // Issue #116 exact scenario: <18, moderate, prevents normal activity, worsening, unsure duration
        StructuredTriageResult result = triageService.assess(input(SeverityLevel.MODERATE,
                ActivityImpact.PREVENTS_NORMAL_ACTIVITY, Progression.WORSENING,
                Duration.UNSURE, PatientGroup.UNDER_18, Set.of()));

        assertFalse(result.emergency());
        assertEquals(SeverityLevel.SEVERE, result.severityLevel());
        assertTrue(result.requiresClinicianReview());
        assertEquals(CareRecommendation.SEE_DOCTOR, result.careRecommendation());
        assertTrue(result.reasonCodes().contains("SENSITIVE_GROUP_ESCALATION"));
        assertTrue(result.reasonCodes().contains("PEDIATRIC_PRECAUTION"));
        assertTrue(result.reasonCodes().contains("DURATION_UNCLEAR"));
    }

    @Test
    void under18MildStableWithoutImpactAllowsSelfCareAtHome() {
        StructuredTriageResult result = triageService.assess(input(SeverityLevel.MILD,
                ActivityImpact.NONE, Progression.STABLE,
                Duration.ONE_TO_THREE_DAYS, PatientGroup.UNDER_18, Set.of()));

        assertFalse(result.emergency());
        assertEquals(SeverityLevel.MILD, result.severityLevel());
        assertFalse(result.requiresClinicianReview());
        assertEquals(CareRecommendation.SELF_CARE_AT_HOME, result.careRecommendation());
    }

    @Test
    void under18MildWithActivityImpactEscalatesToModerateAndRecommendsDoctor() {
        StructuredTriageResult result = triageService.assess(input(SeverityLevel.MILD,
                ActivityImpact.SOME_LIMITATION, Progression.STABLE,
                Duration.ONE_TO_THREE_DAYS, PatientGroup.UNDER_18, Set.of()));

        assertEquals(SeverityLevel.MODERATE, result.severityLevel());
        assertTrue(result.requiresClinicianReview());
        assertEquals(CareRecommendation.SEE_DOCTOR, result.careRecommendation());
        assertTrue(result.reasonCodes().contains("IMPACT_OR_WORSENING_ESCALATION"));
        assertTrue(result.reasonCodes().contains("PEDIATRIC_PRECAUTION"));
    }

    @Test
    void pregnantOrPostpartumPreservesSeverityScoringAndAlwaysRecommendsDoctor() {
        StructuredTriageResult mild = triageService.assess(input(SeverityLevel.MILD,
                ActivityImpact.NONE, Progression.STABLE,
                Duration.ONE_TO_THREE_DAYS, PatientGroup.PREGNANT_OR_RECENTLY_POSTPARTUM, Set.of()));
        StructuredTriageResult escalated = triageService.assess(input(SeverityLevel.MODERATE,
                ActivityImpact.NONE, Progression.WORSENING,
                Duration.ONE_TO_THREE_DAYS, PatientGroup.PREGNANT_OR_RECENTLY_POSTPARTUM, Set.of()));

        assertEquals(SeverityLevel.MILD, mild.severityLevel());
        assertTrue(mild.requiresClinicianReview());
        assertEquals(CareRecommendation.SEE_DOCTOR, mild.careRecommendation());
        assertTrue(mild.reasonCodes().contains("PREGNANT_OR_POSTPARTUM_PRECAUTION"));

        assertEquals(SeverityLevel.SEVERE, escalated.severityLevel());
        assertTrue(escalated.requiresClinicianReview());
        assertEquals(CareRecommendation.SEE_DOCTOR, escalated.careRecommendation());
        assertTrue(escalated.reasonCodes().contains("SENSITIVE_GROUP_ESCALATION"));
        assertTrue(escalated.reasonCodes().contains("PREGNANT_OR_POSTPARTUM_PRECAUTION"));
    }

    @Test
    void unsureGroupUsesReportedAnswersInsteadOfReturningUndetermined() {
        StructuredTriageResult result = triageService.assess(input(SeverityLevel.MODERATE,
                ActivityImpact.NONE, Progression.STABLE,
                Duration.ONE_TO_THREE_DAYS, PatientGroup.UNSURE, Set.of()));

        assertEquals(SeverityLevel.MODERATE, result.severityLevel());
        assertTrue(result.requiresClinicianReview());
        assertEquals(CareRecommendation.SEE_DOCTOR, result.careRecommendation());
        assertTrue(result.reasonCodes().contains("SELF_REPORTED_SEVERITY"));
        assertTrue(result.reasonCodes().contains("PATIENT_GROUP_UNCERTAIN"));
    }

    @Test
    void mildWithWorseningProgressionEscalatesToModerate() {
        StructuredTriageResult result = triageService.assess(input(SeverityLevel.MILD,
                ActivityImpact.NONE, Progression.WORSENING, Duration.ONE_TO_THREE_DAYS,
                PatientGroup.ADULT, Set.of()));

        assertEquals(SeverityLevel.MODERATE, result.severityLevel());
        assertTrue(result.reasonCodes().contains("IMPACT_OR_WORSENING_ESCALATION"));
    }

    @Test
    void mildWithIndependentActivityLimitationEscalatesToModerate() {
        StructuredTriageResult result = triageService.assess(input(SeverityLevel.MILD,
                ActivityImpact.SOME_LIMITATION, Progression.STABLE, Duration.ONE_TO_THREE_DAYS,
                PatientGroup.ADULT, Set.of()));

        assertEquals(SeverityLevel.MODERATE, result.severityLevel());
        assertTrue(result.reasonCodes().contains("IMPACT_OR_WORSENING_ESCALATION"));
    }

    @Test
    void moderateWithWorseningProgressionRequiresDoctor() {
        StructuredTriageResult result = triageService.assess(input(SeverityLevel.MODERATE,
                ActivityImpact.NONE, Progression.WORSENING, Duration.ONE_TO_THREE_DAYS,
                PatientGroup.ADULT, Set.of()));

        assertEquals(CareRecommendation.SEE_DOCTOR, result.careRecommendation());
    }

    @Test
    void moderateThatPreventsNormalActivityRequiresDoctor() {
        StructuredTriageResult result = triageService.assess(input(SeverityLevel.MODERATE,
                ActivityImpact.PREVENTS_NORMAL_ACTIVITY, Progression.STABLE,
                Duration.ONE_TO_THREE_DAYS, PatientGroup.ADULT, Set.of()));

        assertEquals(CareRecommendation.SEE_DOCTOR, result.careRecommendation());
    }

    @Test
    void moderatePersistentSymptomsRequireDoctor() {
        for (Duration duration : Set.of(Duration.MORE_THAN_THREE_DAYS, Duration.RECURRING)) {
            StructuredTriageResult result = triageService.assess(input(SeverityLevel.MODERATE,
                    ActivityImpact.NONE, Progression.STABLE, duration,
                    PatientGroup.ADULT, Set.of()));

            assertEquals(CareRecommendation.SEE_DOCTOR, result.careRecommendation(), duration.name());
        }
    }

    @Test
    void persistentSymptomsRequireDoctorEvenWhenReportedAsMild() {
        for (Duration duration : Set.of(Duration.MORE_THAN_THREE_DAYS, Duration.RECURRING)) {
            StructuredTriageResult result = triageService.assess(input(SeverityLevel.MILD,
                    ActivityImpact.NONE, Progression.STABLE, duration,
                    PatientGroup.ADULT, Set.of()));

            assertEquals(CareRecommendation.SEE_DOCTOR, result.careRecommendation(), duration.name());
        }
    }

    @Test
    void highRiskAbdominalWarningSignsTriggerEmergencyTriage() {
        for (WarningSign warningSign : Set.of(WarningSign.HIGH_FEVER_WITH_ABDOMINAL_PAIN,
                WarningSign.PAIN_RADIATING_TO_BACK_OR_SHOULDER,
                WarningSign.JAUNDICE_WITH_ABDOMINAL_PAIN)) {
            StructuredTriageResult result = triageService.assess(input(SeverityLevel.MILD,
                    ActivityImpact.NONE, Progression.STABLE, Duration.ONE_TO_THREE_DAYS,
                    PatientGroup.ADULT, Set.of(warningSign)));

            assertTrue(result.emergency(), warningSign.name());
            assertEquals(SeverityLevel.SEVERE, result.severityLevel(), warningSign.name());
            assertFalse(result.requiresClinicianReview(), warningSign.name());
            assertTrue(result.reasonCodes().contains("WARNING_SIGNS_PRESENT"), warningSign.name());
        }
    }

    @Test
    void unsureDurationRequiresClinicianReview() {
        StructuredTriageResult result = triageService.assess(input(SeverityLevel.MILD,
                ActivityImpact.NONE, Progression.STABLE, Duration.UNSURE,
                PatientGroup.ADULT, Set.of()));

        assertTrue(result.requiresClinicianReview());
        assertTrue(result.reasonCodes().contains("DURATION_UNCLEAR"));
    }

    @Test
    void newlyAddedReviewWarningsDoNotTriggerEmergency() {
        StructuredTriageResult result = triageService.assess(input(SeverityLevel.MILD,
                ActivityImpact.NONE, Progression.STABLE, Duration.ONE_TO_THREE_DAYS,
                PatientGroup.ADULT, Set.of(WarningSign.UNEXPLAINED_WEIGHT_LOSS,
                        WarningSign.DIFFICULT_OR_PAINFUL_SWALLOWING)));

        assertFalse(result.emergency());
        assertTrue(result.requiresClinicianReview());
        assertEquals(SeverityLevel.MODERATE, result.severityLevel());
        assertEquals(2, result.matchedGroups().size());
    }

    @Test
    void recommendsTheAppropriateCareActionForEachSafetyLevel() {
        StructuredTriageResult emergency = triageService.assess(input(SeverityLevel.MILD,
                ActivityImpact.NONE, Progression.STABLE, Duration.ONE_TO_THREE_DAYS,
                PatientGroup.ADULT, Set.of(WarningSign.BLOOD_IN_VOMIT)));
        StructuredTriageResult needsReview = triageService.assess(input(SeverityLevel.MILD,
                ActivityImpact.NONE, Progression.STABLE, Duration.UNSURE,
                PatientGroup.ADULT, Set.of()));
        StructuredTriageResult severe = triageService.assess(input(SeverityLevel.SEVERE,
                ActivityImpact.NONE, Progression.STABLE, Duration.ONE_TO_THREE_DAYS,
                PatientGroup.ADULT, Set.of()));
        StructuredTriageResult selfCare = triageService.assess(input(SeverityLevel.MILD,
                ActivityImpact.NONE, Progression.STABLE, Duration.ONE_TO_THREE_DAYS,
                PatientGroup.ADULT, Set.of()));

        assertEquals(CareRecommendation.EMERGENCY_CARE, emergency.careRecommendation());
        assertEquals(CareRecommendation.SEE_DOCTOR, needsReview.careRecommendation());
        assertEquals(CareRecommendation.SEE_DOCTOR, severe.careRecommendation());
        assertEquals(CareRecommendation.SELF_CARE_AT_HOME, selfCare.careRecommendation());
    }

    private static SymptomAssessmentInput input(SeverityLevel severity, ActivityImpact impact,
            Progression progression, Duration duration, PatientGroup group,
            Set<WarningSign> warningSigns) {
        return new SymptomAssessmentInput(PrimarySymptom.ABDOMINAL_PAIN, null, duration, severity,
                impact, progression, group, warningSigns);
    }
}
