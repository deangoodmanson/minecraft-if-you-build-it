package ifybi.rules.rating;

/**
 * The Agent's rubric for a House Appraisal (docs/mechanics/14-agent.md, "Appeal";
 * docs/06-rating-service.md, "Appraisals"): facade composition, materials and
 * palette, roof and silhouette, detailing, grounds and lighting, each 0 to 20.
 */
public record HouseRubric(int facade, int materials, int roof, int detail, int grounds) {

    public HouseRubric {
        check("facade", facade);
        check("materials", materials);
        check("roof", roof);
        check("detail", detail);
        check("grounds", grounds);
    }

    /** 0 to 100. */
    public int total() {
        return facade + materials + roof + detail + grounds;
    }

    private static void check(String name, int v) {
        if (v < 0 || v > 20) {
            throw new IllegalArgumentException(name + " out of 0..20: " + v);
        }
    }
}
