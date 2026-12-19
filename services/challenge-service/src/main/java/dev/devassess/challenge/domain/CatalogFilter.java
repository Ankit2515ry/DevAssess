package dev.devassess.challenge.domain;

/** What the caller wants to see. A null field means "any". */
public record CatalogFilter(String stackFamily, Difficulty difficulty, String tag) {

    public static final CatalogFilter NONE = new CatalogFilter(null, null, null);
}
