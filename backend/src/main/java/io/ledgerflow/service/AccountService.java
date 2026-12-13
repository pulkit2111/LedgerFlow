package io.ledgerflow.service;

import io.ledgerflow.entities.Account;
import io.ledgerflow.repository.AccountRepository;

import java.util.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AccountService {
    private final AccountRepository accounts;
    private final WalletService wallets;
    private final PasswordEncoder passwords;
    private final String dummyHash;

    public AccountService(AccountRepository accounts, WalletService wallets, PasswordEncoder passwords) {
        this.accounts = accounts;
        this.wallets = wallets;
        this.passwords = passwords;
        this.dummyHash = passwords.encode(UUID.randomUUID().toString());
    }

    public record Profile(UUID id, String email) {
    }

    @Transactional
    public Profile register(String email, String password) {
        Account account = new Account(email.toLowerCase(Locale.ROOT), passwords.encode(password));
        try {
            accounts.saveAndFlush(account);
        } catch (DataIntegrityViolationException ex) {
            if (ex.getMostSpecificCause() instanceof java.sql.SQLException sql
                    && "23505".equals(sql.getSQLState())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            }
            throw ex;
        }
        wallets.open(account.getId());
        return new Profile(account.getId(), account.getEmail());
    }

    public UUID authenticate(String email, String password) {
        var account = accounts.findByEmail(email.toLowerCase(Locale.ROOT));
        boolean valid = passwords.matches(password, account.map(a -> a.getPasswordHash()).orElse(dummyHash));
        if (!valid || account.isEmpty())
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        return account.get().getId();
    }

    public Profile profile(UUID id) {

        if (id == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }

        return accounts.findById(id)
                .map(account -> new Profile(
                        account.getId(),
                        account.getEmail()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }
}
