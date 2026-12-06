package com.eveassist.industry.internal.project.application;

import com.eveassist.industry.ProjectItemOffer;
import java.util.List;
import org.jmolecules.architecture.cqrs.annotation.Command;

/**
 * Starts a project from the items of a market analysis, with no plan.
 *
 * @param name the project's name
 * @param items the items offered, each type once
 */
@Command
public record StartProjectFromItemsCommand(String name, List<ProjectItemOffer> items) {

    /** The name is stripped, and a blank or over-long one is refused, whatever the page allowed. */
    public StartProjectFromItemsCommand {
        name = name == null ? "" : name.strip();
        if (name.isEmpty() || name.length() > StartProjectCommand.MAX_NAME_LENGTH) {
            throw new InvalidProjectNameException();
        }
        items = List.copyOf(items);
        if (items.isEmpty() || items.stream().map(ProjectItemOffer::type).distinct().count() != items.size()) {
            throw new IllegalArgumentException("A project needs at least one item, and each type once");
        }
    }
}
