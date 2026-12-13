/**
 * Attack alerts to Slack: a user's consent and destination for a character, the alert rules an admin makes, the polling
 * of notifications and the sending. See documentation/architecture/attack-watch.md.
 */
@org.springframework.modulith.ApplicationModule(displayName = "Attack watch",
        allowedDependencies = {"identity", "characters", "esi", "sde", "secrets", "logging"})
package com.eveassist.watch;
