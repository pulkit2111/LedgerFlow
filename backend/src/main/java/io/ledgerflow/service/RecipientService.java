package io.ledgerflow.service;

import io.ledgerflow.dto.History.Profile;
import io.ledgerflow.exception.ApiProblem;
import io.ledgerflow.repository.RecipientRepository;
import java.util.Locale;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static org.springframework.http.HttpStatus.*;

@Service
public class RecipientService {
    private final RecipientRepository directory;

    public RecipientService(RecipientRepository directory) {
        this.directory = directory;
    }

    private String normalize(String value) {
        String handle=value==null ? "" : value.strip().toLowerCase(Locale.ROOT);
        if (!handle.matches("[a-z][a-z0-9_]{2,29}")) {
            throw ApiProblem.invalid("Use a 3 to 30 character handle starting with a letter");
        }
        return handle;
    }

    public Profile mine(UUID owner) {
        return directory.mine(owner).orElseThrow(() ->
                new ApiProblem(NOT_FOUND,"PROFILE_NOT_FOUND","Profile not found"));
    }

    @Transactional
    public Profile save(UUID owner, String displayName, String rawHandle) {
        String name=displayName==null ? "" : displayName.strip();
        if (!name.matches("[\\p{L}][\\p{L}\\p{M} .’'-]{0,59}")) {
            throw ApiProblem.invalid("Enter a name up to 60 characters starting with a letter");
        }
        String handle=normalize(rawHandle);
        try {
            if (!directory.set(owner,name,handle)) {
                throw new ApiProblem(CONFLICT,"HANDLE_LOCKED","An existing handle cannot be changed");
            }
        } catch (DuplicateKeyException ex) {
            throw new ApiProblem(CONFLICT,"HANDLE_TAKEN","Choose another handle");
        }
        return mine(owner);
    }

    public Profile resolve(UUID owner, String handle) {
        return directory.resolve(owner,normalize(handle)).orElseThrow(() ->
                new ApiProblem(NOT_FOUND,"RECIPIENT_NOT_FOUND","Recipient not found"));
    }
}
