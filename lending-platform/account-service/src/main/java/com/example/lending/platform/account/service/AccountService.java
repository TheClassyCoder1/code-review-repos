package com.example.lending.platform.account.service;

import com.example.lending.platform.account.entity.Account;
import com.example.lending.platform.account.kafka.AccountEventProducer;
import com.example.lending.platform.account.repository.AccountRepository;
import com.example.lending.platform.common.dto.AccountDto;
import com.example.lending.platform.common.event.AccountCreatedEvent;
import com.example.lending.platform.common.util.MoneyUtil;
import org.springframework.stereotype.Service;

@Service
public class AccountService {

    private final AccountRepository accountRepository;
    private final AccountEventProducer eventProducer;

    public AccountService(AccountRepository accountRepository, AccountEventProducer eventProducer) {
        this.accountRepository = accountRepository;
        this.eventProducer = eventProducer;
    }

    public AccountDto create(String name, double openingBalance) {
        // "NaN" and "Infinity" parse as doubles and slip past the negative check, corrupting the stored balance.
        if (!Double.isFinite(openingBalance)) {
            throw new IllegalArgumentException("Opening balance must be a finite number");
        }
        if (openingBalance < 0) {
            throw new IllegalArgumentException("Opening balance must not be negative");
        }
        Account account = new Account();
        account.setName(name);
        account.setStatus("ACTIVE");
        account.setBalance(MoneyUtil.round(openingBalance)); // uses SHARED MoneyUtil
        Account saved = accountRepository.save(account);
        eventProducer.publishAccountCreated(new AccountCreatedEvent(saved.getId(), saved.getName()));
        return toDto(saved);
    }

    public AccountDto get(Long id) {
        return accountRepository.findById(id).map(this::toDto).orElse(null);
    }

    private AccountDto toDto(Account a) {
        AccountDto dto = new AccountDto();
        dto.setId(a.getId());
        dto.setName(a.getName());
        dto.setStatus(a.getStatus());
        dto.setBalance(a.getBalance());
        return dto;
    }

    /**
     * Withdraw funds from an account. Applies the shared rounding helper so the
     * ledger and the account agree on cents.
     *
     * @throws IllegalArgumentException if the amount is not positive, or no such account
     * @throws IllegalStateException    if the rounded amount exceeds the balance
     */
    @Transactional
    public AccountDto withdraw(Long id, double amount) {
        if (amount <= 0) {
            throw new IllegalArgumentException("Withdrawal amount must be positive: " + amount);
        }
        // Reject a non-finite amount before rounding: MoneyUtil.round(NaN) is NaN, and every
        // comparison against NaN is false, so a NaN would slip past the balance check below.
        if (Double.isNaN(amount) || Double.isInfinite(amount)) {
            throw new IllegalArgumentException("Withdrawal amount must be a finite number: " + amount);
        }
        Account account = accountRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Account not found: " + id));
        // Round once, up front: the debit, the balance check and the stored balance all read the
        // same cents value, so the amount checked is exactly the amount charged. Rounding before
        // the check is deliberate — checking the raw amount would reject a withdrawal the ledger
        // would then happily debit at the rounded value.
        double rounded = MoneyUtil.round(amount);
        if (rounded > account.getBalance()) {
            throw new IllegalStateException(
                    "Insufficient balance: requested " + rounded + ", available " + account.getBalance());
        }
        account.setBalance(MoneyUtil.round(account.getBalance() - rounded));
        return toDto(accountRepository.save(account));
    }
}
