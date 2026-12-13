package io.ledgerflow.service;

import io.ledgerflow.entities.Wallet;
import io.ledgerflow.repository.WalletRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

import java.util.UUID;

@Service
public class WalletService {

    private final WalletRepository wallets;

    public WalletService(WalletRepository wallets) {
        this.wallets = wallets;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void open(UUID ownerId) {
        wallets.save(new Wallet(ownerId));
    }

    public static record Balance(
        UUID id,
        String currency,
        long balancePaise
    ) {}

    public Balance balance(UUID ownerId) {

        Wallet wallet = wallets.findByOwnerId(ownerId)
                .orElseThrow();

        return new Balance(
                wallet.getId(),
                wallet.getCurrency(),
                wallet.getBalancePaise()
        );
    }
}