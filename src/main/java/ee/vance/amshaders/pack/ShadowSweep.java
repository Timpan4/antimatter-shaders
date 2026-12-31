package ee.vance.amshaders.pack;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Whether something can be in the picture itself, or throw its shadow into it: its box, and all the way the light goes on behind it. Render thread. */
public final class ShadowSweep {
    /** How far a shadow falls: from the farthest that casts to the edge of the map. */
    private static final float FALL = 96;
    /** What a figure may stand out of its box, and what the eye turns until the map is drawn again. */
    private static final double ROOM = 1.5;

    private final Vector4f[] planes = {new Vector4f(), new Vector4f(), new Vector4f(), new Vector4f(), new Vector4f(), new Vector4f()};
    private final float[] falls = new float[6];
    private final Matrix4f both = new Matrix4f();
    private final Vector3f light = new Vector3f();

    /** For this frame. {@code fromLight}: from the light's space to the space around the camera, the light looks along -z. */
    public void look(Matrix4fc projection, Matrix4fc view, Matrix4fc fromLight) {
        fromLight.transformDirection(light.set(0, 0, -1)).normalize(FALL);
        projection.mul(view, both);
        for (int i = 0; i < 6; i++) {
            both.frustumPlane(i, planes[i]);
            falls[i] = planes[i].x * light.x + planes[i].y * light.y + planes[i].z * light.z;
        }
    }

    private final Matrix4f wide = new Matrix4f(), back = new Matrix4f();
    private final Vector3f near = new Vector3f(), ray = new Vector3f();

    /** Leave ten degrees on either side for turns while the map is kept. Scale whole rows for view bobbing. */
    public void lookAround(Matrix4fc projection, Matrix4fc view, Matrix4fc fromLight) {
        wide.identity().scale(shrink(projection.m00()), shrink(projection.m11()), 1).mul(projection);
        look(wide, view, fromLight);
    }

    private static float shrink(float scale) {
        double half = Math.atan(1.0 / scale);
        if (!(half > 0 && half < Math.toRadians(89))) return 1;
        double wider = Math.min(half + Math.toRadians(10), Math.toRadians(89));
        return (float) (1 / (scale * Math.tan(wider)));
    }

    /** All four corner rays must still lie inside the sides of the last sweep. */
    public boolean covers(Matrix4fc projection, Matrix4fc view) {
        projection.mul(view, back).invert();
        for (int i = 0; i < 4; i++) {
            int x = (i & 1) * 2 - 1, y = (i & 2) - 1;
            back.transformProject(x, y, -1, near);
            back.transformProject(x, y, 0, ray).sub(near);
            for (int j = 0; j < 4; j++) {
                Vector4f p = planes[j];
                if (!(p.x * ray.x + p.y * ray.y + p.z * ray.z >= 0)) return false;
            }
        }
        return true;
    }

    /** The box, from the camera. */
    public boolean seen(double x0, double y0, double z0, double x1, double y1, double z1) {
        return seen(x0, y0, z0, x1, y1, z1, true);
    }

    /** Without a caster limit the pack may reach farther than the usual map. */
    public boolean seen(double x0, double y0, double z0, double x1, double y1, double z1, boolean limited) {
        if (!limited && x0 < 10 && x1 > -10 && y0 < 10 && y1 > -10 && z0 < 10 && z1 > -10) return true;
        // A single stretch of the shadow must reach the inside of all six planes.
        double start = 0, end = limited ? 1 : Double.POSITIVE_INFINITY;
        for (int i = 0; i < 6; i++) {
            Vector4f p = planes[i];
            double d = p.x * (p.x > 0 ? x1 : x0) + p.y * (p.y > 0 ? y1 : y0) + p.z * (p.z > 0 ? z1 : z0) + p.w + ROOM;
            if (falls[i] > 0) start = Math.max(start, -d / falls[i]);
            else if (falls[i] < 0) end = Math.min(end, -d / falls[i]);
            else if (falls[i] == 0 && d < 0) return false;
            if (end < start) return false;
        }
        return true;
    }
}
