package com.eveassist.industry.internal.project.progress.application;

import com.eveassist.industry.internal.project.progress.domain.ProgressLine;
import java.util.List;

/**
 * One item of the progress, with its name and, while some of it is missing, where else it is held.
 *
 * @param invented whether it is built from invented copies, whose datacores and decryptors are not worked out yet
 */
public record ProgressRow(ProgressLine line, String name, boolean invented, List<GatherPlace> elsewhere) {
}
