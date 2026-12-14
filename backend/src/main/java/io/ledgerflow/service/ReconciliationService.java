package io.ledgerflow.service;

import io.ledgerflow.repository.ReconciliationRepository;
import io.ledgerflow.repository.ReconciliationRepository.Report;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ReconciliationService {
    private final ReconciliationRepository repository;

    public ReconciliationService(ReconciliationRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly=true)
    public Report check(UUID owner) {
        return repository.check(owner).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
