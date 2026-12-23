package com.example.budgetapp.util.autotrack;

/** Raised inside a Room write transaction when another source already committed this payment. */
public final class DuplicateFingerprintException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public DuplicateFingerprintException() {
        super("该交易已由其他通道提交");
    }
}
