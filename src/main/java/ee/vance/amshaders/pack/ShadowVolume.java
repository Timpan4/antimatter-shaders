package ee.vance.amshaders.pack;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * The room a box and its shadow can take: the box swept along the light without end. For every camera plane the part of the way is kept on
 * which the box can be on the inner side; the box is only left out when nothing of the way remains. So casters outside the picture whose shadow
 * can fall into it stay, however far away they are. Render thread.
 */
public final class ShadowVolume {
    /** Extra view on every side of a map that is to outlive a small turn of the camera. */
    public static final double PAD = Math.toRadians(10);

    private final Matrix4f clip = new Matrix4f();
    private final Vector3f ray = new Vector3f();
    private final Vector4f plane = new Vector4f();
    private final double[] planes = new double[6*5];
    private boolean ready;
    private double eyeX,eyeY,eyeZ;

    public void reset() { ready=false; }

    public void set(Matrix4f projection, Matrix4f view, Matrix4f inverseLight,
                    double x,double y,double z) {
        ready=false;
        eyeX=x; eyeY=y; eyeZ=z;
        projection.mul(view,clip);
        inverseLight.transformDirection(ray.set(0,0,-1)).normalize();
        if (!ray.isFinite()) return;
        for (int i=0;i<6;i++) {
            clip.frustumPlane(i,plane);
            if (!plane.isFinite()) return;
            int k=5*i;
            planes[k]=plane.x; planes[k+1]=plane.y; planes[k+2]=plane.z;
            planes[k+3]=plane.w;
            planes[k+4]=plane.x*ray.x+plane.y*ray.y+plane.z*ray.z;
        }
        ready=true;
    }

    public boolean misses(double x0,double y0,double z0,double x1,double y1,double z1) {
        if (!ready || !(x1>=x0 && y1>=y0 && z1>=z0)
                || !Double.isFinite(x0+y0+z0+x1+y1+z1)) return false;
        x0-=eyeX; y0-=eyeY; z0-=eyeZ;
        x1-=eyeX; y1-=eyeY; z1-=eyeZ;
        // Nearby geometry, animated model extents and shadow filter footprint.
        if (x0<10 && x1> -10 && y0<10 && y1> -10 && z0<10 && z1> -10) return false;
        double enter=0, exit=Double.POSITIVE_INFINITY;
        for (int k=0;k<planes.length;k+=5) {
            double a=planes[k],b=planes[k+1],c=planes[k+2],slope=planes[k+4];
            double d=a*(a>0?x1:x0)+b*(b>0?y1:y0)+c*(c>0?z1:z0)+planes[k+3]+2.0;
            // A parallel sweep never crosses this plane. A tiny nonzero
            // slope still constrains the valid interval via the other planes.
            if (slope==0) {
                if (d<0) return true;
                continue;
            }
            if (slope>0) enter=Math.max(enter,-d/slope);
            else exit=Math.min(exit,-d/slope);
            if (exit<enter) return true;
        }
        return false;
    }

    /** The projection with PAD added to each side. Scaling the whole clip row
     * keeps view bobbing and off-centre terms, which share the matrix. */
    public static Matrix4f padded(Matrix4fc projection, Matrix4f into) {
        float x=shrink(projection.m00()), y=shrink(projection.m11());
        into.set(projection);
        into.m00(into.m00()*x).m10(into.m10()*x).m20(into.m20()*x).m30(into.m30()*x);
        into.m01(into.m01()*y).m11(into.m11()*y).m21(into.m21()*y).m31(into.m31()*y);
        return into;
    }

    private static float shrink(float m) {
        double half=Math.atan(1/(double)m);
        if (!(half>0)) return 1;
        double wide=Math.min(half+PAD,Math.toRadians(89));
        return wide<=half ? 1 : (float)(1/Math.tan(wide)/m);
    }

    /** Whether the four corner rays of the current view stay inside the padded
     * view. The eye is taken as unmoved, so callers bound its travel. */
    public static boolean containsFrustum(Matrix4fc projection, Matrix4fc view,
                                          Matrix4fc paddedProjection, Matrix4fc paddedView) {
        Matrix4f back=projection.mul(view,new Matrix4f()).invert();
        Matrix4f into=paddedProjection.mul(paddedView,new Matrix4f());
        if (!back.isFinite() || !into.isFinite()) return false;
        Vector4f side=new Vector4f();
        Vector3f near=new Vector3f(), ray=new Vector3f();
        for (int corner=0;corner<4;corner++) {
            float x=(corner&1)==0?-1:1, y=(corner&2)==0?-1:1;
            back.transformProject(x,y,-1,near);
            back.transformProject(x,y,0,ray).sub(near).normalize();
            if (!ray.isFinite()) return false;
            for (int i=0;i<4;i++) {
                into.frustumPlane(i,side);
                // Negated so an invalid plane also fails.
                if (!(side.x*ray.x+side.y*ray.y+side.z*ray.z>=-1.0E-5f)) return false;
            }
        }
        return true;
    }
}
