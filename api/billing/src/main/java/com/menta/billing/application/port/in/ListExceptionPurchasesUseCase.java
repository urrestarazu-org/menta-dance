package com.menta.billing.application.port.in;

import com.menta.billing.application.dto.ExceptionPurchasePage;

/** The admin inbox of purchases stuck in {@code EXCEPTION}, with who bought each one. */
public interface ListExceptionPurchasesUseCase {

    /**
     * Reads one page, oldest first, resolving every buyer with a single batch lookup. The caller rejects a
     * {@code size} above 50; this does not clamp.
     */
    ExceptionPurchasePage list(int page, int size);
}
