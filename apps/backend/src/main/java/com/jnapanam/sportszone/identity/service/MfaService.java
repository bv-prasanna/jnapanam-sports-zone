package com.jnapanam.sportszone.identity.service;

import com.jnapanam.sportszone.common.exception.MfaChallengeRequiredException;
import com.jnapanam.sportszone.common.exception.InvalidMfaCodeException;
import com.jnapanam.sportszone.common.exception.MfaEmailDeliveryException;
import com.jnapanam.sportszone.identity.model.RoleName;
import com.jnapanam.sportszone.identity.model.User;
import com.jnapanam.sportszone.notification.model.Notification;
import com.jnapanam.sportszone.notification.model.NotificationChannel;
import com.jnapanam.sportszone.notification.provider.NotificationProviderRegistry;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MfaService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Logger LOG = LoggerFactory.getLogger(MfaService.class);
    @Value("${app.security.privileged-mfa-required:true}")
    boolean required;
    @Value("${app.security.customer-mfa-required:true}")
    boolean customerRequired;
    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;
    private final NotificationProviderRegistry providers;
    private final boolean localConsoleMfa;


    public MfaService(JdbcTemplate jdbc, PasswordEncoder encoder, NotificationProviderRegistry providers,
            @Value("${app.security.local-console-mfa:false}") boolean localConsoleMfa,
            Environment environment) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.providers = providers;
        if (localConsoleMfa && (!environment.acceptsProfiles(Profiles.of("local"))
                || environment.acceptsProfiles(Profiles.of("prod", "production", "uat", "test")))) {
            throw new IllegalStateException("Console MFA is allowed only with the local profile");
        }
        this.localConsoleMfa = localConsoleMfa;
    }

    public boolean privileged(User user) {
        return user.getRoles().stream().anyMatch(role ->
                role.getName() == RoleName.ADMIN || role.getName() == RoleName.SUPER_ADMIN);
    }

    @Transactional(noRollbackFor = {MfaChallengeRequiredException.class, InvalidMfaCodeException.class})
    public void verifyOrChallenge(User user, String code) {
        if (privileged(user) ? !required : !customerRequired) return;
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select enabled,challenge_hash,challenge_expires_at,challenge_attempts,challenge_sent_at from privileged_mfa where user_id=? for update",
                user.getId());
        if (rows.isEmpty()) {
            jdbc.update("insert into privileged_mfa(id,user_id,enabled) values(?,?,true)",
                    UUID.randomUUID(), user.getId());
            challenge(user);
            throw new MfaChallengeRequiredException();
        }

        Map<String, Object> row = rows.get(0);
        if (!Boolean.TRUE.equals(row.get("enabled"))) return;
        String hash = (String) row.get("challenge_hash");
        Object expiry = row.get("challenge_expires_at");
        Instant expiresAt = asInstant(expiry);

        int attempts = row.get("challenge_attempts") instanceof Number value ? value.intValue() : 0;
        Instant sentAt = asInstant(row.get("challenge_sent_at"));

        if (code == null || code.isBlank()) {
            if (sentAt != null && sentAt.isAfter(Instant.now().minusSeconds(60))) {
                throw new MfaChallengeRequiredException();
            }
            challenge(user);
            throw new MfaChallengeRequiredException();
        }
        if (attempts >= 5 || hash == null || expiresAt == null || Instant.now().isAfter(expiresAt))
            throw new InvalidMfaCodeException();
        if (!code.matches("[0-9]{6}") || !encoder.matches(code, hash)) {
            int nextAttempts = attempts + 1;
            if (nextAttempts >= 5) {
                jdbc.update("update privileged_mfa set challenge_hash=null,challenge_expires_at=null,challenge_attempts=?,updated_at=now() where user_id=?",
                        nextAttempts, user.getId());
            } else {
                jdbc.update("update privileged_mfa set challenge_attempts=?,updated_at=now() where user_id=?",
                        nextAttempts, user.getId());
            }
            throw new InvalidMfaCodeException();
        }
        jdbc.update("update privileged_mfa set challenge_hash=null,challenge_expires_at=null,challenge_attempts=0,updated_at=now() where user_id=?",
                user.getId());
    }

    private static Instant asInstant(Object value) {
        if (value instanceof Instant instant) return instant;
        if (value instanceof Timestamp timestamp) return timestamp.toInstant();
        if (value instanceof OffsetDateTime offsetDateTime) return offsetDateTime.toInstant();
        if (value instanceof java.util.Date date) return date.toInstant();
        return null;
    }

    private void challenge(User user) {
        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        String hash = encoder.encode(code);
        // Deliver immediately, just as registration verification does. A queued security
        // notification is not sufficient: this endpoint has no authenticated dispatcher.
        // If SMTP fails, do not persist an unusable challenge or claim the code was sent.
        Notification email = new Notification(user, NotificationChannel.EMAIL, "SECURITY",
                "Jnapanam sign-in verification code",
                "Your verification code is " + code + ". It expires in 10 minutes.");
        if (!localConsoleMfa) {
            try {
                if (user.getEmail() == null || user.getEmail().isBlank())
                    throw new IllegalStateException("No verified email destination");
                String providerReference = providers.provider(NotificationChannel.EMAIL).send(email);
                if (providerReference == null || providerReference.isBlank())
                    throw new IllegalStateException("No email provider confirmation");
            } catch (RuntimeException ex) {
                // Log only a safe class name, never the OTP, mailbox or provider details.
                LOG.warn("MFA email provider failed: exceptionClass={}", ex.getClass().getSimpleName());
                throw new MfaEmailDeliveryException();
            }
        }
        jdbc.update("update privileged_mfa set challenge_hash=?,challenge_expires_at=?,challenge_attempts=0,challenge_sent_at=now(),updated_at=now() where user_id=?",
                hash, Timestamp.from(Instant.now().plusSeconds(600)), user.getId());
        if (localConsoleMfa) System.out.println("[LOCAL TEST ONLY] MFA code for " + user.getEmail() + ": " + code);
    }
}
