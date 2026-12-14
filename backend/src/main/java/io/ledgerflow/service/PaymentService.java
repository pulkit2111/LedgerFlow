package io.ledgerflow.service;

import io.ledgerflow.exception.PaymentDeclined;
import io.ledgerflow.repository.PaymentRepository;
import io.ledgerflow.repository.PaymentRepository.Receipt;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
public class PaymentService {
    private final PaymentRepository payments;

    public PaymentService(PaymentRepository payments) {
        this.payments = payments;
    }

    @Transactional
    public Receipt deposit(UUID owner, UUID key, long amount) {
        return execute(owner, key, null, amount);
    }

    @Transactional
    public Receipt transfer(UUID owner, UUID key, UUID recipient, long amount) {
        if (recipient == null)
            throw new ResponseStatusException(BAD_REQUEST);
        return execute(owner, key, recipient, amount);
    }

    private Receipt execute(UUID owner, UUID key, UUID recipient, long amount) {
        if (amount <= 0)
            throw new ResponseStatusException(BAD_REQUEST);
        var locked = payments.lock(owner, recipient);
        var mine = locked.stream().filter(w -> w.owner().equals(owner)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
        boolean deposit = recipient == null;
        UUID credit = deposit ? mine.id() : recipient;
        String kind = deposit ? "DEPOSIT" : "TRANSFER";

        // Re-read after locking so concurrent retries see the first committed receipt.
        var previous = payments.previous(owner, key);
        if (previous.isPresent()) {
            var old = previous.get();
            if (old.amountPaise() != amount || !old.kind().equals(kind)
                    || !old.creditWallet().equals(credit)) {
                throw new ResponseStatusException(CONFLICT, "Key reused for another request");
            }
            return old;
        }

        if (mine.id().equals(recipient))
            throw new ResponseStatusException(BAD_REQUEST);
        var target = locked.stream().filter(w -> w.id().equals(credit)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
        if (!deposit && mine.balance() < amount) {
            throw new PaymentDeclined(PaymentDeclined.Reason.INSUFFICIENT_FUNDS);
        }
        if (target.balance() > Long.MAX_VALUE - amount) {
            throw new PaymentDeclined(PaymentDeclined.Reason.BALANCE_LIMIT_EXCEEDED);
        }
        var receipt = new Receipt(UUID.randomUUID(), kind, deposit ? null : mine.id(), credit, amount);
        payments.post(owner, key, receipt);
        return receipt;
    }
}
