package dev.devassess.identity.app;

import dev.devassess.identity.domain.ProviderProfile;
import dev.devassess.identity.domain.User;
import dev.devassess.identity.infra.persistence.UserStore;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/** Finds the DevAssess user behind a provider account, or creates one at the first sign-in. */
@Service
public class SignInService {

    private final UserStore users;
    private final TransactionOperations transaction;

    SignInService(UserStore users, TransactionOperations transaction) {
        this.users = users;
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
        UUID id = users.findByIdentity(profile.provider(), profile.subject()).orElseGet(() -> {
            // Link to an existing user only through a verified email. With an unverified one, anybody
            // could type your address at a provider and take over your account.
            UUID userId = profile.verifiedEmail() == null
                    ? users.create(profile)
                    : users.findByEmail(profile.verifiedEmail()).orElseGet(() -> users.create(profile));
            users.link(userId, profile.provider(), profile.subject());
            return userId;
        });
        users.recordSignIn(id, profile);
        return users.find(id).orElseThrow();
    }
}
