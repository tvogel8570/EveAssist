package com.eveassist.industry.internal.analysis.application;

/** What is stored for one item: its row and the breakdown behind it. */
public record AnalysisResultItem(AnalysisRow row, AnalysisBreakdownV1 breakdown) {
}
