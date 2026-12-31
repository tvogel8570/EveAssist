package com.eveassist.industry.internal.project.progress.application;

import java.time.Instant;

/**
 * A job of a project, as listed on its progress page.
 *
 * @param activity  ESI's activity id
 * @param status    ESI's status of the job
 * @param at        when it was delivered, or when it ends
 * @param installer the account's own character who installed it, or null for another member
 */
public record JobRow(String name, int activity, int runs, String status, Instant at, String installer) {
}
