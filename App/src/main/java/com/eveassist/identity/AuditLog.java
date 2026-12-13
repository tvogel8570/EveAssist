package com.eveassist.identity;

/**
 * The admin audit log. Every admin action that changes something about an account is recorded here: which admin, what,
 * which account and when. Entries are kept for a year and nothing in the app changes or removes one before that.
 */
public interface AuditLog {

    /** Records an action of {@code admin} on the account {@code subject}. {@code action} is a fixed, short code. */
    void record(Viewer admin, String action, AccountId subject);
}
