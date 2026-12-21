package dev.devassess.identity.app;

import dev.devassess.identity.domain.ProviderProfile;
import dev.devassess.identity.domain.User;
import dev.devassess.identity.infra.persistence.AuditStore;
import dev.devassess.identity.infra.persistence.UserStore;
import dev.devassess.platform.events.AuditRecordedV1;
import dev.devassess.platform.events.Topics;
import dev.devassess.platform.events.UserRegisteredV1;
import dev.devassess.platform.events.UserUpdatedV1;
import dev.devassess.platform.events.UuidV7;
import dev.devassess.platform.outbox.Outbox;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/** Finds the DevAssess user behind a provider account, or creates one at the first sign-in. */
@Service
public class SignInService {

    private final UserStore users;
    private final AuditStore audit;
    private final Outbox outbox;
    private final TransactionOperations transaction;

    SignInService(UserStore users, AuditStore audit, Outbox outbox, TransactionOperations transaction) {
        this.users = users;
        this.audit = audit;
        this.outbox = outbox;
        this.transaction = transaction;
    }

    public User signIn(ProviderProfile profile) {
        try {
            return transaction.execute(status -> findOrCreate(profile));
        } catch (DuplicateKeyException e) {
            // Two first sign-ins at the same moment. The other one won, so now the user exists.
            return transaction.execute(status -> findOrCreate(profile));
        }
    }

    private User findOrCreate(ProviderProfile profile) {
        Optional<UUID> known = users.findByIdentity(profile.provider(), profile.subject());
        UUID id = known.orElseGet(() -> {
            // Link to an existing user only through a verified email. With an unverified one, anybody
            // could type your address at a provider and take over your account.
            UUID userId = profile.verifiedEmail() == null
                    ? users.create(profile)
                    : users.findByEmail(profile.verifiedEmail()).orElseGet(() -> users.create(profile));
            users.link(userId, profile.provider(), profile.subject());
            return userId;
        });
        users.recordSignIn(id, profile);
        User user = users.find(id).orElseThrow();
        audit.add(UuidV7.create(), Instant.now(), "identity-service",
                new AuditRecordedV1(id, "SIGN_IN", "user/" + id, null,
                        Map.of("provider", profile.provider(), "newUser", String.valueOf(known.isEmpty()))));
        // Other services keep a copy of the name and the address. Sending them at every sign-in also
        // repairs the copy of a service that was started later.
        outbox.add(Topics.USER_EVENTS, id, "user", id, known.isEmpty()
                ? new UserRegisteredV1(id, user.displayName(), user.email())
                : new UserUpdatedV1(id, user.displayName(), user.email()));
        return user;
    }
}
