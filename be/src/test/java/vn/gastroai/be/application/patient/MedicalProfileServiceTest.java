package vn.gastroai.be.application.patient;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import vn.gastroai.be.api.patient.MedicalProfileRequest;
import vn.gastroai.be.api.patient.MedicalProfileResponse;
import vn.gastroai.be.domain.auth.Patient;
import vn.gastroai.be.domain.patient.MedicalProfile;
import vn.gastroai.be.infrastructure.persistence.postgres.MedicalProfileRepository;
import vn.gastroai.be.infrastructure.persistence.postgres.PatientRepository;

import java.time.LocalDate;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MedicalProfileServiceTest {

    private final MedicalProfileRepository medicalProfileRepository = mock(MedicalProfileRepository.class);
    private final PatientRepository patientRepository = mock(PatientRepository.class);
    private final MedicalProfileService service =
            new MedicalProfileService(medicalProfileRepository, patientRepository, new ObjectMapper());

    private static MedicalProfileRequest sampleRequest(String medicalHistory, Long version) {
        return new MedicalProfileRequest(
                version,
                LocalDate.of(1995, 5, 20), "MALE", new BigDecimal("172.25"), new BigDecimal("67.5"),
                medicalHistory,
                List.of("Penicillin"), List.of("Viem dai trang man"), List.of("Cat ruot thua 2020"),
                List.of("Omeprazole 20mg"), List.of("Khong dung nap lactose"),
                "Nguyen Van B", "0901234567", "Cha");
    }

    @Test
    void getProfileReturnsEmptyDefaultsWhenPatientHasNotDeclaredYet() {
        when(medicalProfileRepository.findByPatientId(1L)).thenReturn(Optional.empty());

        MedicalProfileResponse response = service.getProfile(1L);

        assertFalse(response.exists());
        assertTrue(response.allergies().isEmpty());
        assertTrue(response.chronicConditions().isEmpty());
        assertTrue(response.dietaryRestrictions().isEmpty());
    }

    @Test
    void upsertCreatesNewProfileWhenNoneExists() {
        Patient patient = new Patient();
        patient.setId(1L);
        when(medicalProfileRepository.findByPatientId(1L)).thenReturn(Optional.empty());
        when(patientRepository.findById(1L)).thenReturn(Optional.of(patient));
        when(medicalProfileRepository.saveAndFlush(any(MedicalProfile.class))).thenAnswer(inv -> inv.getArgument(0));

        MedicalProfileResponse response = service.upsertProfile(
                1L, sampleRequest("Tung phau thuat ruot thua nam 2020", null));

        assertTrue(response.exists());
        assertEquals(LocalDate.of(1995, 5, 20), response.dateOfBirth());
        assertEquals("MALE", response.gender());
        assertEquals(new BigDecimal("172.25"), response.heightCm());
        assertEquals(new BigDecimal("67.5"), response.weightKg());
        var captor = org.mockito.ArgumentCaptor.forClass(MedicalProfile.class);
        verify(medicalProfileRepository).saveAndFlush(captor.capture());
        when(medicalProfileRepository.findByPatientId(1L)).thenReturn(Optional.of(captor.getValue()));
        assertEquals(new BigDecimal("67.5"), service.getProfile(1L).weightKg());
        assertEquals(List.of("Viem dai trang man"), response.chronicConditions());
        assertEquals(List.of("Cat ruot thua 2020"), response.pastSurgeries());
        assertEquals(List.of("Omeprazole 20mg"), response.currentMedications());
        assertEquals(List.of("Khong dung nap lactose"), response.dietaryRestrictions());
        assertEquals("Nguyen Van B", response.emergencyContactName());
        assertEquals("0901234567", response.emergencyContactPhone());
    }

    @Test
    void upsertRejectsIncompleteEmergencyContactBeforeSaving() {
        MedicalProfileRequest incomplete = new MedicalProfileRequest(
                null, null, null, null, null, null,
                List.of(), List.of(), List.of(), List.of(), List.of(),
                "Nguyen Van B", null, "Cha");

        assertThrows(IllegalArgumentException.class, () -> service.upsertProfile(1L, incomplete));
        verify(medicalProfileRepository, never()).saveAndFlush(any());
    }

    @Test
    void upsertUpdatesExistingProfileInsteadOfCreatingDuplicate() {
        Patient patient = new Patient();
        patient.setId(1L);
        MedicalProfile existing = new MedicalProfile();
        existing.setPatient(patient);
        existing.setMedicalHistory("Cu");
        existing.setVersion(0L);
        when(medicalProfileRepository.findByPatientId(1L)).thenReturn(Optional.of(existing));
        when(medicalProfileRepository.saveAndFlush(any(MedicalProfile.class))).thenAnswer(inv -> inv.getArgument(0));

        MedicalProfileResponse response = service.upsertProfile(1L, sampleRequest("Moi", 0L));

        assertEquals("Moi", response.medicalHistory());
        // Khong duoc goi patientRepository (khong tao ban ghi moi) khi da co san profile.
        verify(patientRepository, never()).findById(any());
    }

    @Test
    void upsertRejectsStaleVersionWithoutChangingExistingProfile() {
        Patient patient = new Patient();
        patient.setId(1L);
        MedicalProfile existing = new MedicalProfile();
        existing.setPatient(patient);
        existing.setMedicalHistory("Du lieu moi nhat");
        existing.setVersion(2L);
        when(medicalProfileRepository.findByPatientId(1L)).thenReturn(Optional.of(existing));

        assertThrows(IllegalStateException.class,
                () -> service.upsertProfile(1L, sampleRequest("Du lieu tu tab cu", 1L)));

        assertEquals("Du lieu moi nhat", existing.getMedicalHistory());
        verify(medicalProfileRepository, never()).saveAndFlush(any());
    }

    @Test
    void upsertReportsConflictWhenConcurrentFirstCreateHitsUniqueConstraint() {
        Patient patient = new Patient();
        patient.setId(1L);
        when(medicalProfileRepository.findByPatientId(1L)).thenReturn(Optional.empty());
        when(patientRepository.findById(1L)).thenReturn(Optional.of(patient));
        when(medicalProfileRepository.saveAndFlush(any(MedicalProfile.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate patient_id"));

        assertThrows(IllegalStateException.class,
                () -> service.upsertProfile(1L, sampleRequest("Du lieu", null)));
    }
}
