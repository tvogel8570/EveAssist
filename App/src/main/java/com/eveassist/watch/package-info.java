/**
 * Attack alerts to Slack: a user's switch and alert rules for a character, the account's destinations, the polling of
 * notifications and the sending. See documentation/architecture/attack-watch.md.
 */
@org.springframework.modulith.ApplicationModule(displayName = "Attack watch",
        allowedDependencies = {"identity", "characters", "esi", "sde", "secrets", "logging"})
package com.eveassist.watch;
