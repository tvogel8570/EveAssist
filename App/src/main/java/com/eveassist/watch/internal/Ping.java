package com.eveassist.watch.internal;

/** Whom an alert calls: everyone in the channel, those active now, or nobody. Each service says it in its own way. */
public enum Ping {
    EVERYONE, ACTIVE, NONE
}
