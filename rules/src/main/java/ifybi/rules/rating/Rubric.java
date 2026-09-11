package ifybi.rules.rating;

/**
 * The judge's rubric for a town Visit (docs/06-rating-service.md, "Judging";
 * docs/mechanics/08-reviewer-and-scoring.md, "How a Visit sees the town"): five
 * criteria, each 0 to 20, palette coherence, roofline and silhouette variety,
 * detailing and depth, landscaping and lighting, and layout legibility.
 */
public record Rubric(int palette, int silhouette, int detail, int landscaping, int layout) {

    public Rubric {
        check("palette", palette);
        check("silhouette", silhouette);
        check("detail", detail);
        check("landscaping", landscaping);
        check("layout", layout);
    }

    /** 0 to 100. */
    public int total() {
        return palette + silhouette + detail + landscaping + layout;
    }

    private static void check(String name, int v) {
        if (v < 0 || v > 20) {
            throw new IllegalArgumentException(name + " out of 0..20: " + v);
        }
    }
}
