package com.eveassist.industry.internal.analysis.application;

import java.util.List;

/**
 * A branch of the market tree that holds something an analysis can rank.
 *
 * @param items how many ranked products are in this branch or below it
 */
public record BranchNode(int id, String name, int items, List<BranchNode> children) {

    public BranchNode {
        children = List.copyOf(children);
    }
}
