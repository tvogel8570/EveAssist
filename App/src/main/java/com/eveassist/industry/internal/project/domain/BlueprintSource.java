package com.eveassist.industry.internal.project.domain;

/**
 * Where an item's blueprint comes from: an ME and TE typed in, the blueprints the developer owns (the splitter chooses), or
 * copies invented for it (documentation/architecture/invention-in-plans-and-projects.md).
 */
public enum BlueprintSource {
    TYPED,
    OWNED,
    INVENTED
}
