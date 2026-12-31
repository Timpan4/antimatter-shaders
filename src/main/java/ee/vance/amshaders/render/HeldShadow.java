package ee.vance.amshaders.render;

import ee.vance.amshaders.pack.ShadowVolume;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/** What the last map with casters covers: the view it was made for with {@link ShadowVolume#PAD} on every side, for a while. Render thread. */
final class HeldShadow {
    private final Matrix4f wide = new Matrix4f(), view = new Matrix4f(), exact = new Matrix4f();
    private double x, y, z;
    private long stamp;
    private boolean valid;

    void forget() {
        valid = false;
    }

    void remember(long now, double cx, double cy, double cz, Matrix4fc projection, Matrix4fc modelView) {
        ShadowVolume.padded(projection, wide);
        exact.set(projection);
        view.set(modelView);
        x = cx;
        y = cy;
        z = cz;
        stamp = now;
        valid = true;
    }

    /** Young enough, from less than a block away, and nothing in view that may have been left out. */
    boolean covers(long now, int limitMs, double cx, double cy, double cz, Matrix4fc projection, Matrix4fc modelView) {
        long age = now - stamp;
        double dx = cx - x, dy = cy - y, dz = cz - z;
        if (!valid || age < 0 || age >= limitMs * 1_000_000L || !(dx * dx + dy * dy + dz * dz < 1)) return false;
        return view.equals(modelView) && exact.equals(projection) || ShadowVolume.containsFrustum(projection, modelView, wide, view);
    }
}
