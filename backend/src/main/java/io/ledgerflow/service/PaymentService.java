package io.ledgerflow.service;

import io.ledgerflow.monitoring.PaymentMetrics;
import io.ledgerflow.exception.ApiProblem;
import io.ledgerflow.exception.PaymentDeclined;
import io.ledgerflow.exception.PaymentDeclined.Reason;
import io.ledgerflow.repository.AttemptRepository;
import io.ledgerflow.repository.PaymentRepository;
import io.ledgerflow.repository.PaymentRepository.Receipt;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@Transactional(propagation = Propagation.NEVER)
public class PaymentService {
    private final PaymentMetrics metrics;
    private final RiskService risk;
    private final PaymentRepository payments;
    private final AttemptRepository attempts;
    private final TransactionTemplate tx;

    public PaymentService(PaymentRepository payments, AttemptRepository attempts,
                          PlatformTransactionManager manager, RiskService risk, PaymentMetrics metrics) {
        this.metrics = metrics;
        this.risk = risk;
        this.payments = payments;
        this.attempts = attempts;
        this.tx = new TransactionTemplate(manager);
    }

    public Receipt deposit(UUID owner, UUID key, long amount) {
        return execute(owner, key, null, amount);
    }

    public Receipt transfer(UUID owner, UUID key, UUID recipient, long amount) {
        if (recipient == null) throw ApiProblem.invalid("Recipient is required");
        return execute(owner, key, recipient, amount);
    }

    private record Result(Receipt receipt, Reason decline) {}

    private Receipt execute(UUID owner, UUID key, UUID recipient, long amount) {
        if (amount <= 0) throw ApiProblem.invalid("Amount must be positive");

        // Commit the request first. An interrupted posting can resume with this exact key.
        tx.executeWithoutResult(s -> attempts.reserve(owner, key, recipient, amount));
        return finish(owner,key,recipient,amount,null);
    }

    public Receipt refund(UUID owner, UUID key, UUID original) {
        Objects.requireNonNull(original);
        tx.executeWithoutResult(s -> attempts.reserveRefund(owner,key,original));
        return finish(owner,key,null,0,original);
    }

    private Receipt finish(UUID owner, UUID key, UUID recipient, long amount, UUID original) {
        Result result = Objects.requireNonNull(tx.execute(s -> settle(owner,key,recipient,amount,original)));

        // A business decline is durable. Throw only after that transaction has committed.
        if (result.decline() != null) throw new PaymentDeclined(result.decline());
        return result.receipt();
    }

    private Result settle(UUID owner, UUID key, UUID recipient, long amount, UUID original) {
        var attempt = attempts.lock(owner, key);
        var receipt = attempt.receipt();
        boolean refund = original != null;
        boolean deposit = !refund && recipient == null;
        boolean matches = refund
                ? original.equals(attempt.refundOf()) && receipt.kind().equals("REFUND")
                : receipt.amountPaise() == amount && receipt.kind().equals(deposit ? "DEPOSIT" : "TRANSFER")
                    && (deposit || recipient.equals(receipt.creditWallet()));
        if (!matches) {
            throw new ApiProblem(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT",
                    "This key already identifies a different payment");
        }
        if ("COMPLETED".equals(attempt.status())) return new Result(receipt, null);
        if ("FAILED".equals(attempt.status())) return new Result(null, Reason.valueOf(attempt.failure()));

        var locked = payments.lock(owner, deposit ? null : receipt.creditWallet());
        var mine = locked.stream().filter(w -> w.owner().equals(owner)).findFirst().orElseThrow();
        var target = locked.stream().filter(w -> w.id().equals(receipt.creditWallet())).findFirst().orElseThrow();
        if (!mine.id().equals(deposit ? receipt.creditWallet() : receipt.debitWallet())) {
            throw new IllegalStateException("Wallet ownership changed");
        }

        Reason decline = null;
        // Check again under both wallet locks. Distinct keys may race on the same transfer.
        if (refund && attempts.refunded(original)) {
            decline = Reason.ALREADY_REFUNDED;
        } else if (!deposit && mine.balance() < receipt.amountPaise()) {
            decline = Reason.INSUFFICIENT_FUNDS;
        } else if (target.balance() > Long.MAX_VALUE - receipt.amountPaise()) {
            decline = Reason.BALANCE_LIMIT_EXCEEDED;
        } else if (!deposit && !refund) {
            decline = risk.assess(owner, receipt.transactionId(), receipt.amountPaise());
        }

        // The journal, wallet updates, outbox and terminal state commit together.
        if (decline == null) payments.post(owner, key, receipt, original);
        attempts.finish(receipt.transactionId(), decline);
        metrics.onSettlement(receipt.kind(), decline == null);
        return new Result(receipt, decline);
    }
}
