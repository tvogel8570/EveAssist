package com.eveassist.industry.internal.project.progress.domain;

import com.eveassist.sde.TypeId;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * Where one item of a project stands.
 *
 * @param built   whether the project makes it, so that what is missing is to build, and otherwise to buy
 * @param needed  what is still to be built takes, and for a product the quantity the project delivers
 * @param have    what the project's containers hold
 * @param inJobs  what running manufacturing jobs will deliver
 * @param missing what is needed less what is held and in jobs, never below zero
 * @param surplus what is held or in jobs beyond the need
 */
@ValueObject
public record ProgressLine(TypeId type, boolean built, long needed, long have, long inJobs, long missing,
        long surplus) {
}
