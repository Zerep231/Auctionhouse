package dev.ahs.model;

/** SQL fragments come only from these constants, never from command arguments. */
public enum BrowseSort {
    NEWEST("created_at DESC, id DESC", "Mới nhất"),
    OLDEST("created_at ASC, id ASC", "Cũ nhất"),
    PRICE_ASC("price ASC, id DESC", "Giá tăng dần"),
    PRICE_DESC("price DESC, id DESC", "Giá giảm dần");

    private final String sql;
    private final String label;

    BrowseSort(String sql, String label) {
        this.sql = sql;
        this.label = label;
    }

    public String sql() { return sql; }
    public String label() { return label; }
    public BrowseSort next() { return values()[(ordinal() + 1) % values().length]; }
}
