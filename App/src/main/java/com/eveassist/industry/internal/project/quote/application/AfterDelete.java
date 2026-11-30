package com.eveassist.industry.internal.project.quote.application;

/** What a Quoted project becomes when its latest quote is deleted and an older one is left: the user chooses. */
public enum AfterDelete {
    /** A Draft with the products and settings it has. */
    DRAFT,
    /** Still quoted, with the products and settings of the quote that is now the latest. */
    PREVIOUS
}
