package vn.gastroai.be.config;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AllowedOriginsTest {

    @Test
    void splitsCommaSeparatedOriginsAndTrimsSpaces() {
        assertEquals(List.of("http://localhost:5173", "http://192.168.1.*:5173"),
                AllowedOrigins.parse(" http://localhost:5173 , http://192.168.1.*:5173 ,"));
    }

    @Test
    void singleOriginStillWorks() {
        assertEquals(List.of("http://localhost:5173"), AllowedOrigins.parse("http://localhost:5173"));
    }

    @Test
    void rejectsEmptyValue() {
        assertThrows(IllegalStateException.class, () -> AllowedOrigins.parse(" , "));
    }

    @Test
    void rejectsWildcardBecauseCmsUsesCookies() {
        assertThrows(IllegalStateException.class, () -> AllowedOrigins.parse("http://localhost:5173,*"));
    }
}
