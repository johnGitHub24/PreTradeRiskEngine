package com.trading.riskledger.ledger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Case LEDGER-001：買入過帳寫入借現金／貸持倉且合計相等。
 */
@ExtendWith(MockitoExtension.class)
class LedgerPostingServiceTest {

    @Mock
    private JournalEntryRepository journalEntryRepository;
    @Mock
    private LedgerLineRepository ledgerLineRepository;
    @Mock
    private LedgerAccountRepository ledgerAccountRepository;

    @InjectMocks
    private LedgerPostingService service;

    @Test
    void postBuyFillWritesBalancedLegs() {
        LedgerAccount cash = new LedgerAccount("ACC-1:CASH", "cash", LedgerAccountType.LIABILITY, 1L);
        LedgerAccount pos = new LedgerAccount("ACC-1:POSITION", "pos", LedgerAccountType.LIABILITY, 1L);
        setId(cash, 10L);
        setId(pos, 11L);

        when(ledgerAccountRepository.findByCode("ACC-1:CASH")).thenReturn(Optional.of(cash));
        when(ledgerAccountRepository.findByCode("ACC-1:POSITION")).thenReturn(Optional.of(pos));

        JournalEntry entry = new JournalEntry(99L, "BUY");
        setId(entry, 5L);
        when(journalEntryRepository.save(any())).thenReturn(entry);

        LedgerLine debit = LedgerLine.debit(5L, 10L, new BigDecimal("500"));
        LedgerLine credit = LedgerLine.credit(5L, 11L, new BigDecimal("500"));
        when(ledgerLineRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(ledgerLineRepository.findByJournalEntryId(5L)).thenReturn(List.of(debit, credit));

        Long id = service.postBuyFill(99L, 1L, new BigDecimal("500"), "AAPL");
        assertEquals(5L, id);

        ArgumentCaptor<LedgerLine> lineCaptor = ArgumentCaptor.forClass(LedgerLine.class);
        verify(ledgerLineRepository, org.mockito.Mockito.times(2)).save(lineCaptor.capture());
        List<LedgerLine> lines = lineCaptor.getAllValues();
        BigDecimal d = lines.stream().map(LedgerLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal c = lines.stream().map(LedgerLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, d.compareTo(c));
    }

    private static void setId(Object entity, Long id) {
        try {
            var f = entity.getClass().getDeclaredField("id");
            f.setAccessible(true);
            f.set(entity, id);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
