package com.eveassist.sde;

import java.math.BigDecimal;

/**
 * An item an invention attempt can use to change its outcome: one of the 8 of the SDE's group <i>Generic Decryptor</i>.
 *
 * @param chanceMultiplier what the chance of success is multiplied by (attribute 1112)
 * @param runs the runs it adds to the invented copy (attribute 1124), which can be negative
 * @param me the material efficiency it adds to the copy (attribute 1113), which can be negative
 * @param te the time efficiency it adds to the copy (attribute 1114), which can be negative
 */
public record Decryptor(TypeId type, BigDecimal chanceMultiplier, int runs, int me, int te) {
}
