package vn.gastroai.be.application.patient;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import vn.gastroai.be.api.patient.FoodSensitivityProfileResponse;
import vn.gastroai.be.domain.notification.MedicationReminder;
import vn.gastroai.be.domain.patient.BristolLog;
import vn.gastroai.be.domain.patient.FoodDiaryEntry;
import vn.gastroai.be.domain.patient.MedicalProfile;
import vn.gastroai.be.infrastructure.persistence.postgres.BristolLogRepository;
import vn.gastroai.be.infrastructure.persistence.postgres.FoodDiaryEntryRepository;
import vn.gastroai.be.infrastructure.persistence.postgres.MedicalProfileRepository;
import vn.gastroai.be.infrastructure.persistence.postgres.MedicationReminderRepository;

import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * UC0017 noi voi UC0009/UC0010/UC0011/UC0013/UC0015/UC0022 - ghep du lieu suc khoe ca nhan cua
 * benh nhan dang chat (ho so benh ly, nhat ky an uong/Bristol gan day, lich nhac thuoc dang
 * bat, ho so nhay cam thuc pham) vao ngu canh prompt cua RagQueryService/StreamingRagQueryService,
 * de AI tra loi ca nhan hoa duoc thay vi chi dua vao kho tri thuc chung. Truoc khi co class nay,
 * AI luon tra loi "khong co quyen truy cap ho so" du benh nhan da khai bao day du - vi khong co
 * code nao doc lai du lieu nay ca.
 *
 * Chi doc du lieu CUA CHINH benh nhan dang goi (patientId lay tu JWT o ChatController, khong
 * nhan tu client) - khong co nguy co lo du lieu cheo giua cac benh nhan.
 */
@Service
public class PatientContextService {

    private static final int MAX_BRISTOL_ENTRIES = 15;
    private static final int MAX_MEAL_ENTRIES = 15;
    private static final int SENSITIVITY_ANALYSIS_DAYS = 90;
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final MedicalProfileRepository medicalProfileRepository;
    private final BristolLogRepository bristolLogRepository;
    private final FoodDiaryEntryRepository foodDiaryEntryRepository;
    private final MedicationReminderRepository medicationReminderRepository;
    private final FoodSymptomCorrelationService foodSymptomCorrelationService;
    private final ObjectMapper objectMapper;

    public PatientContextService(
            MedicalProfileRepository medicalProfileRepository,
            BristolLogRepository bristolLogRepository,
            FoodDiaryEntryRepository foodDiaryEntryRepository,
            MedicationReminderRepository medicationReminderRepository,
            FoodSymptomCorrelationService foodSymptomCorrelationService,
            ObjectMapper objectMapper) {
        this.medicalProfileRepository = medicalProfileRepository;
        this.bristolLogRepository = bristolLogRepository;
        this.foodDiaryEntryRepository = foodDiaryEntryRepository;
        this.medicationReminderRepository = medicationReminderRepository;
        this.foodSymptomCorrelationService = foodSymptomCorrelationService;
        this.objectMapper = objectMapper;
    }

    /**
     * Tra ve doan van de noi vao system prompt, hoac "" neu benh nhan chua khai bao/ghi nhan
     * gi (tranh bom prompt bang 1 doan toan "chua co du lieu" vo ich).
     */
    public String buildContext(Long patientId) {
        if (patientId == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();

        appendMedicalProfile(sb, patientId);
        appendBristolLogs(sb, patientId);
        appendFoodDiary(sb, patientId);
        appendMedicationReminders(sb, patientId);
        appendFoodSensitivity(sb, patientId);

        if (sb.isEmpty()) {
            return "";
        }
        return "\n\nThong tin suc khoe ca nhan CUA DUNG benh nhan dang hoi (tu ho so/nhat ky ho " +
                "da tu khai bao trong app, KHONG phai ket qua xet nghiem/chan doan y te) - dung de " +
                "ca nhan hoa loi khuyen sinh hoat/an uong cho phu hop voi ho, KHONG duoc tu dua ra " +
                "chan doan benh hay tu y thay doi lieu thuoc dang dung:\n" + sb;
    }

    private void appendMedicalProfile(StringBuilder sb, Long patientId) {
        Optional<MedicalProfile> maybeProfile = medicalProfileRepository.findByPatientId(patientId);
        if (maybeProfile.isEmpty()) {
            return;
        }
        MedicalProfile profile = maybeProfile.get();
        List<String> parts = new ArrayList<>();
        if (profile.getDateOfBirth() != null) {
            int age = Period.between(profile.getDateOfBirth(), LocalDate.now()).getYears();
            parts.add(age + " tuoi");
        }
        if (profile.getGender() != null && !profile.getGender().isBlank()) {
            parts.add("gioi tinh " + profile.getGender());
        }
        if (profile.getHeightCm() != null && profile.getWeightKg() != null) {
            parts.add(profile.getHeightCm() + "cm/" + profile.getWeightKg() + "kg");
        }
        addListField(parts, "benh nen", profile.getChronicConditions());
        addListField(parts, "di ung", profile.getAllergies());
        addListField(parts, "tien su phau thuat", profile.getPastSurgeries());
        addListField(parts, "thuoc dang dung (tu khai, khong can lich nhac)", profile.getCurrentMedications());
        addListField(parts, "che do an dac biet/khong dung nap", profile.getDietaryRestrictions());
        if (profile.getMedicalHistory() != null && !profile.getMedicalHistory().isBlank()) {
            parts.add("tien su benh: " + profile.getMedicalHistory().trim());
        }
        if (parts.isEmpty()) {
            return;
        }
        sb.append("- Ho so benh ly: ").append(String.join("; ", parts)).append('\n');
    }

    private void addListField(List<String> parts, String label, String json) {
        List<String> values = parseJsonArray(json);
        if (!values.isEmpty()) {
            parts.add(label + ": " + String.join(", ", values));
        }
    }

    private List<String> parseJsonArray(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() { });
        } catch (Exception exception) {
            return List.of();
        }
    }

    private void appendBristolLogs(StringBuilder sb, Long patientId) {
        List<BristolLog> logs = bristolLogRepository
                .findByPatientIdOrderByLoggedAtDesc(patientId, PageRequest.of(0, MAX_BRISTOL_ENTRIES))
                .getContent();
        if (logs.isEmpty()) {
            return;
        }
        String summary = logs.stream()
                .map(entry -> DATE_FMT.format(entry.getLoggedAt().atZone(ZoneId.systemDefault()).toLocalDate())
                        + ": loai " + entry.getBristolType())
                .collect(Collectors.joining("; "));
        sb.append("- Nhat ky Bristol gan day (thang 1-7, loai 1-2 va 6-7 la bat thuong): ")
                .append(summary).append('\n');
    }

    private void appendFoodDiary(StringBuilder sb, Long patientId) {
        List<FoodDiaryEntry> meals = foodDiaryEntryRepository
                .findByPatientIdOrderByEatenAtDesc(patientId, PageRequest.of(0, MAX_MEAL_ENTRIES))
                .getContent();
        if (meals.isEmpty()) {
            return;
        }
        String summary = meals.stream()
                .map(meal -> {
                    String line = DATE_FMT.format(meal.getEatenAt().atZone(ZoneId.systemDefault()).toLocalDate())
                            + ": " + meal.getDescription();
                    if (meal.getSymptomsAfterMeal() != null && !meal.getSymptomsAfterMeal().isBlank()) {
                        line += " (sau do co trieu chung: " + meal.getSymptomsAfterMeal() + ")";
                    }
                    return line;
                })
                .collect(Collectors.joining("; "));
        sb.append("- Nhat ky an uong gan day: ").append(summary).append('\n');
    }

    private void appendMedicationReminders(StringBuilder sb, Long patientId) {
        List<MedicationReminder> reminders = medicationReminderRepository
                .findActiveForDateAndPatientId(patientId, LocalDate.now());
        if (reminders.isEmpty()) {
            return;
        }
        String summary = reminders.stream()
                .map(reminder -> reminder.getDosage() == null || reminder.getDosage().isBlank()
                        ? reminder.getMedicineName()
                        : reminder.getMedicineName() + " (" + reminder.getDosage() + ")")
                .collect(Collectors.joining(", "));
        sb.append("- Dang co lich nhac uong thuoc: ").append(summary).append('\n');
    }

    private void appendFoodSensitivity(StringBuilder sb, Long patientId) {
        FoodSensitivityProfileResponse sensitivity =
                foodSymptomCorrelationService.analyze(patientId, SENSITIVITY_ANALYSIS_DAYS);
        if (!sensitivity.hasEnoughData() || sensitivity.topCorrelations().isEmpty()) {
            return;
        }
        String summary = sensitivity.topCorrelations().stream()
                .limit(5)
                .map(item -> item.foodKeyword() + " (" + Math.round(item.correlationPercent())
                        + "% so lan an kem trieu chung)")
                .collect(Collectors.joining(", "));
        sb.append("- Ho so nhay cam thuc pham (phan tich tu nhat ky): ").append(summary).append('\n');
    }
}
