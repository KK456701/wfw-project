package com.shanyan.account.service.impl;

import com.shanyan.account.entity.AccountIdempotent;
import com.shanyan.account.mapper.AccountIdempotentMapper;
import com.shanyan.account.mapper.AccountMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AccountServiceImplTest {

    private AccountMapper accountMapper;
    private AccountIdempotentMapper idempotentMapper;
    private AccountServiceImpl service;

    @BeforeEach
    void setUp() {
        accountMapper = mock(AccountMapper.class);
        idempotentMapper = mock(AccountIdempotentMapper.class);
        service = new AccountServiceImpl();
        ReflectionTestUtils.setField(service, "baseMapper", accountMapper);
        ReflectionTestUtils.setField(service, "accountIdempotentMapper", idempotentMapper);
    }

    @Test
    void rejectsNegativeAmountBeforeDatabaseAccess() {
        assertThrows(IllegalArgumentException.class,
                () -> service.deductBalance(1001L, new BigDecimal("-1"), "order-1"));

        verify(accountMapper, never()).deductBalance(any(), any());
    }

    @Test
    void deductsOnceForNewBusinessId() {
        when(idempotentMapper.insert(any(AccountIdempotent.class))).thenReturn(1);
        when(accountMapper.deductBalance(1001L, new BigDecimal("10.00"))).thenReturn(1);

        assertTrue(service.deductBalance(1001L, new BigDecimal("10.00"), "order-1"));
        verify(accountMapper).deductBalance(1001L, new BigDecimal("10.00"));
    }

    @Test
    void duplicateBusinessIdDoesNotDeductAgain() {
        when(idempotentMapper.insert(any(AccountIdempotent.class)))
                .thenThrow(new DuplicateKeyException("duplicate"));

        assertTrue(service.deductBalance(1001L, new BigDecimal("10.00"), "order-1"));
        verify(accountMapper, never()).deductBalance(any(), any());
    }
}
