package dev.ragdoll.physics;

/** Vanilla humanoid model proportions. The baby head is larger relative to its limbs. */
public enum BipedSize {
    ADULT(1, 1),
    BABY(0.5, 0.75),
    HUSK(1.0625, 1.0625),
    HUSK_BABY(0.53125, 0.796875),
    TALL(1.2, 1.2);

    public final double body;
    private final double head;

    BipedSize(double body, double head) {
        this.body = body;
        this.head = head;
    }

    public double part(int part) { return part == Skeleton.HEAD ? head : body; }
}
