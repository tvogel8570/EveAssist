package com.eveassist.watch.internal;

import java.util.List;

/** A service alerts can be sent through, and the settings of it that a user gives for a character. */
public enum ServiceType {

    SLACK(List.of(new Setting("token", true)));

    /** One named setting. A secret one is stored encrypted and never shown again. */
    public record Setting(String name, boolean secret) {
    }

    private final List<Setting> characterSettings;

    ServiceType(List<Setting> characterSettings) {
        this.characterSettings = characterSettings;
    }

    public List<Setting> characterSettings() {
        return characterSettings;
    }
}
