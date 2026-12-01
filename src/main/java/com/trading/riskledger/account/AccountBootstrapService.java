package com.trading.riskledger.account;

import com.trading.riskledger.hold.AtomicHoldService;
import com.trading.riskledger.ledger.JournalEntry;
import com.trading.riskledger.ledger.JournalEntryRepository;
import com.trading.riskledger.ledger.LedgerAccount;
import com.trading.riskledger.ledger.LedgerAccountRepository;
import com.trading.riskledger.ledger.LedgerAccountType;
import com.trading.riskledger.ledger.LedgerLine;
import com.trading.riskledger.ledger.LedgerLineRepository;
import com.trading.riskledger.ledger.LedgerPostingService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/**
 * 【職責】開戶＋入金＋Hold 初始化（Seeder／併發測試共用）。
 * 【技巧】入金雙式：借 SYSTEM_BANK（若無則建）、貸客戶可用資金負債。
 */
@Service
public class AccountBootstrapService {

    private final TradingAccountRepository tradingAccountRepository;
    private final LedgerAccountRepository ledgerAccountRepository;
    private final JournalEntryRepository journalEntryRepository;
    private final LedgerLineRepository ledgerLineRepository;
    private final AtomicHoldService atomicHoldService;

    public AccountBootstrapService(TradingAccountRepository tradingAccountRepository,
                                   LedgerAccountRepository ledgerAccountRepository,
                                   JournalEntryRepository journalEntryRepository,
                                   LedgerLineRepository ledgerLineRepository,
                                   AtomicHoldService atomicHoldService) {
        this.tradingAccountRepository = tradingAccountRepository;
        this.ledgerAccountRepository = ledgerAccountRepository;
        this.journalEntryRepository = journalEntryRepository;
        this.ledgerLineRepository = ledgerLineRepository;
        this.atomicHoldService = atomicHoldService;
    }

    /**
     * 建立帳戶並注入初始可用資金。
     */
    @Transactional
    public TradingAccount openWithFunds(String accountCode, String displayName, BigDecimal funds) {
        TradingAccount account = tradingAccountRepository.save(new TradingAccount(accountCode, displayName));
        LedgerAccount bank = ledgerAccountRepository.findByCode("SYSTEM_BANK")
                .orElseGet(() -> ledgerAccountRepository.save(
                        new LedgerAccount("SYSTEM_BANK", "System Bank Clearing", LedgerAccountType.ASSET, null)));
        LedgerAccount cash = ledgerAccountRepository.save(
                new LedgerAccount(LedgerPostingService.cashCode(account.getId()),
                        "User Available Cash", LedgerAccountType.LIABILITY, account.getId()));
        ledgerAccountRepository.save(
                new LedgerAccount(LedgerPostingService.positionCode(account.getId()),
                        "Settlement Payable / Position", LedgerAccountType.LIABILITY, account.getId()));

        JournalEntry opening = journalEntryRepository.save(new JournalEntry(null, "Opening deposit " + funds));
        ledgerLineRepository.save(LedgerLine.debit(opening.getId(), bank.getId(), funds));
        ledgerLineRepository.save(LedgerLine.credit(opening.getId(), cash.getId(), funds));

        atomicHoldService.initAvailable(account.getId(), funds);
        return account;
    }
}
