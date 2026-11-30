package dev.ragdoll.physics;

/** Vanilla humanoid model proportions. The baby head is larger relative to its limbs. */
public enum BipedSize {
    ADULT(1, 1),
    BABY(0.5, 0.75);

    public final double body;
    private final double head;

    BipedSize(double body, double head) {
        this.body = body;
        this.head = head;
    }

    public double part(int part) { return part == Skeleton.HEAD ? head : body; }
}
