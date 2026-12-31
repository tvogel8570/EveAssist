package com.eveassist.inventory;

/**
 * Where reading one of the account's corporations stands.
 *
 * @param problem why the last attempt failed, or null
 */
public record StockSource(long eveCorporationId, String corporationName, State state, String problem) {

    public enum State {
        /** Not read yet, and not being read now. */
        NEVER,
        RUNNING,
        /** The last read worked. */
        CURRENT,
        /** The last attempt failed. What is stored is still used. */
        FAILED,
        /** None of the account's characters in it is a Director. */
        NO_DIRECTOR,
        /** A Director is linked, but needs authorization or lacks a permission. */
        NEEDS_AUTHORIZATION
    }
}
