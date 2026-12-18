package com.eveassist.esi.internal;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
record EsiAffiliation(@JsonProperty("corporation_id") long corporationId, @JsonProperty("alliance_id") Long allianceId) {
}
