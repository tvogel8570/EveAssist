/**
 * A character's own market orders and wallet: collecting them, signed in or in the background, and the Market page. Public
 * prices are the {@code market} module's. See documentation/architecture/trading.md.
 */
@org.springframework.modulith.ApplicationModule(displayName = "Trading",
        allowedDependencies = {"identity", "characters", "esi", "sde", "logging"})
package com.eveassist.trading;
