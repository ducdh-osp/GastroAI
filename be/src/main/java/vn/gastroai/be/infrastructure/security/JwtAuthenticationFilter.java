package vn.gastroai.be.infrastructure.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import vn.gastroai.be.domain.auth.Patient;
import vn.gastroai.be.infrastructure.logging.RequestIdFilter;
import vn.gastroai.be.infrastructure.persistence.postgres.PatientRepository;
import vn.gastroai.be.infrastructure.persistence.postgres.RevokedTokenRepository;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Authenticates patient JWT bearer tokens and applies token revocation/version checks. */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);

    private final JwtService jwt;
    private final PatientRepository patients;
    private final RevokedTokenRepository revoked;

    public JwtAuthenticationFilter(JwtService jwt, PatientRepository patients,
                                   RevokedTokenRepository revoked) {
        this.jwt = jwt;
        this.patients = patients;
        this.revoked = revoked;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            Claims claims;
            Long patientId;
            try {
                claims = jwt.parse(header.substring(7));
                patientId = Long.valueOf(claims.getSubject());
            } catch (JwtException | IllegalArgumentException ignored) {
                // Invalid, expired, or malformed tokens are anonymous requests.
                chain.doFilter(request, response);
                return;
            }

            try {
                Optional<Patient> patient = patients.findById(patientId);
                Number tokenVersion = claims.get("version", Number.class);
                if (patient.isPresent()
                        && !revoked.existsById(claims.getId())
                        && tokenVersion != null
                        && !patient.get().isAdminLocked()
                        && (patient.get().getLockedUntil() == null
                                || !patient.get().getLockedUntil().isAfter(Instant.now()))
                        && patient.get().getTokenVersion() == tokenVersion.intValue()) {
                    var authentication = new UsernamePasswordAuthenticationToken(
                            patientId,
                            null,
                            List.of(new SimpleGrantedAuthority(
                                    "ROLE_" + patient.get().getRole().name())));
                    SecurityContextHolder.getContext().setAuthentication(authentication);
                    // Log kỹ thuật: ai gọi request này (vd PATIENT#12). RequestIdFilter dọn MDC khi xong request.
                    MDC.put(RequestIdFilter.MDC_ACTOR, patient.get().getRole().name() + "#" + patientId);
                }
            } catch (RuntimeException exception) {
                // Infrastructure failures need visibility; they are not invalid JWTs.
                log.warn("JWT authentication lookup failed for {} {}", request.getMethod(),
                        request.getRequestURI(), exception);
            }
        }
        chain.doFilter(request, response);
    }
}
